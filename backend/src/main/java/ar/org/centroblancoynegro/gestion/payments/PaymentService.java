package ar.org.centroblancoynegro.gestion.payments;

import ar.org.centroblancoynegro.gestion.accountingperiods.AccountingPeriods;
import ar.org.centroblancoynegro.gestion.auth.AuthenticatedUser;
import ar.org.centroblancoynegro.gestion.charges.ChargeStatus;
import ar.org.centroblancoynegro.gestion.checks.CheckDtos.CheckResponse;
import ar.org.centroblancoynegro.gestion.checks.ReceivedChecks;
import ar.org.centroblancoynegro.gestion.checks.ReceivedChecks.NewCheck;
import ar.org.centroblancoynegro.gestion.clubsettings.ClubSettingsRepository;
import ar.org.centroblancoynegro.gestion.emails.EmailOutbox;
import ar.org.centroblancoynegro.gestion.financialaccounts.FinancialAccount;
import ar.org.centroblancoynegro.gestion.financialaccounts.FinancialAccountRepository;
import ar.org.centroblancoynegro.gestion.financialaccounts.FinancialAccountType;
import ar.org.centroblancoynegro.gestion.paymentmethods.PaymentMethodRepository;
import ar.org.centroblancoynegro.gestion.paymentmethods.PaymentMethodResponse;
import ar.org.centroblancoynegro.gestion.payments.PaymentDtos.NamedReference;
import ar.org.centroblancoynegro.gestion.payments.PaymentDtos.PaidCharge;
import ar.org.centroblancoynegro.gestion.payments.PaymentDtos.PaymentRequest;
import ar.org.centroblancoynegro.gestion.payments.PaymentDtos.PaymentResponse;
import ar.org.centroblancoynegro.gestion.payments.PaymentDtos.PersonReference;
import ar.org.centroblancoynegro.gestion.payments.PaymentRepository.LockedCharge;
import ar.org.centroblancoynegro.gestion.payments.PaymentRepository.NewPayment;
import ar.org.centroblancoynegro.gestion.payments.PaymentRepository.Payer;
import ar.org.centroblancoynegro.gestion.payments.PaymentRepository.PayingMember;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiExceptionHandler;
import ar.org.centroblancoynegro.gestion.web.ApiProblem;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;

/**
 * El cobro de cargos pendientes de un socio en el club (US-51), también con un
 * cheque (US-59). Todo va en una transacción: el pago, sus cargos, el cheque, el
 * número de recibo y el correo en la cola.
 * Si algo falla no queda nada, ni siquiera el número consumido.
 */
@Service
public class PaymentService {

    private final PaymentRepository payments;
    private final PaymentMethodRepository methods;
    private final FinancialAccountRepository accounts;
    private final AccountingPeriods accountingPeriods;
    private final ReceivedChecks checks;
    private final ClubSettingsRepository settings;
    private final EmailOutbox outbox;
    private final Clock clock;

    public PaymentService(PaymentRepository payments,
                          PaymentMethodRepository methods,
                          FinancialAccountRepository accounts,
                          AccountingPeriods accountingPeriods,
                          ReceivedChecks checks,
                          ClubSettingsRepository settings,
                          EmailOutbox outbox,
                          Clock clock) {
        this.payments = payments;
        this.methods = methods;
        this.accounts = accounts;
        this.accountingPeriods = accountingPeriods;
        this.checks = checks;
        this.settings = settings;
        this.outbox = outbox;
        this.clock = clock;
    }

    /**
     * Se responde el primer error en este orden: datos, fecha futura, fechas del
     * cheque, socio inexistente, medio y cuenta desactivados, medio y cuenta
     * incompatibles, mes contable cerrado, cargos en débito, cargos que ya no están
     * pendientes, importe del cheque distinto del total y cheque ya registrado.
     *
     * <p>El pagador se guarda como viene: la pantalla lo propone, y no tiene por
     * qué ser a quien se le reclama cada cargo.
     */
    @Transactional
    public PaymentResponse create(PaymentRequest request, AuthenticatedUser user) {
        Resolved resolved = resolve(request);
        PayingMember member = resolved.member();
        Payer payer = resolved.payer();
        PaymentMethodResponse method = resolved.method();
        FinancialAccount account = resolved.account();
        NewCheck check = resolved.check();

        if (request.paidOn().isAfter(LocalDate.now(clock))) {
            throw problem(400, "La fecha del pago es posterior a hoy", "FUTURE_PAYMENT_DATE");
        }
        if (check != null) {
            checks.requireAcceptableDates(check);
        }
        if (member == null) {
            throw problem(404, "El socio no existe", "MEMBER_NOT_FOUND");
        }
        checkMethodAndAccount(method, account);
        accountingPeriods.requireOpen(request.paidOn());

        List<LockedCharge> charges = payments.lockCharges(request.chargeIds());
        rejectAny(charges, LockedCharge::inDebit, "Hay cargos en un lote de débito presentado", "CHARGE_IN_DEBIT");
        rejectAny(charges, charge -> charge.status() != ChargeStatus.PENDING,
                "Hay cargos que ya no están pendientes", "CHARGE_NOT_PENDING");

        BigDecimal total = charges.stream().map(LockedCharge::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (check != null) {
            requireSameAmount(check, total);
            checks.requireNotRegistered(check);
        }
        // La serie se bloquea al final: los demás cobros la esperan lo menos posible.
        String receiptNumber = ReceiptSeries.DESK.format(settings.nextDeskReceipt());
        long id = payments.insert(new NewPayment(receiptNumber, request.payerPersonId(), method.id(),
                account.getId(), request.paidOn(), total, user.getId()));
        payments.markPaid(id, request.chargeIds());
        CheckResponse registeredCheck = check == null ? null : checks.registerFromPayment(check, id, user.getId());

        String email = receiptAddress(payer, member);
        PaymentResponse response = new PaymentResponse(id, receiptNumber, request.paidOn(), total,
                payer == null ? null : new PersonReference(payer.id(), payer.firstName(), payer.lastName()),
                new NamedReference(method.id(), method.name()),
                new NamedReference(account.getId(), account.getName()),
                new PersonReference(user.getId(), user.getFirstName(), user.getLastName()),
                charges.stream().map(c -> new PaidCharge(c.id(), c.description(), c.amount())).toList(),
                email, registeredCheck);
        if (email != null) {
            outbox.enqueueReceipt(id, email, "Recibo N° " + receiptNumber, receiptPayload(response, member));
        }
        return response;
    }

    /**
     * Busca todo lo que el pedido nombra e informa juntos los campos que faltan o
     * no existen. Si el socio no existe no se puede saber si los cargos son suyos:
     * eso se responde después, como socio inexistente.
     */
    private Resolved resolve(PaymentRequest request) {
        PayingMember member = request.memberId() == null ? null
                : payments.findMember(request.memberId()).orElse(null);
        Payer payer = request.payerPersonId() == null ? null
                : payments.findPerson(request.payerPersonId()).orElse(null);
        PaymentMethodResponse method = request.paymentMethodId() == null ? null
                : methods.findByIdForShare(request.paymentMethodId()).orElse(null);
        FinancialAccount account = request.financialAccountId() == null ? null
                : accounts.findByIdForShare(request.financialAccountId()).orElse(null);

        List<String> fields = new ArrayList<>();
        if (request.memberId() == null) {
            fields.add("memberId");
        }
        if (!isValidSelection(request.chargeIds())
                || (member != null && !payments.allBelongTo(request.memberId(), request.chargeIds()))) {
            fields.add("chargeIds");
        }
        if (request.payerPersonId() != null && payer == null) {
            fields.add("payerPersonId");
        }
        if (method == null) {
            fields.add("paymentMethodId");
        }
        if (account == null) {
            fields.add("financialAccountId");
        }
        if (request.paidOn() == null) {
            fields.add("paidOn");
        }
        NewCheck check = request.check() == null ? null : ReceivedChecks.clean(request.check());
        if (account != null && (account.getAccountType() == FinancialAccountType.CHECKS) != (check != null)) {
            // Falta el cheque, o sobra porque la cuenta no es de cartera.
            fields.add("check");
        } else if (check != null) {
            ReceivedChecks.invalidFields(check).forEach(field -> fields.add("check." + field));
        }
        if (!fields.isEmpty()) {
            throw new ApiException(ApiExceptionHandler.validationError(fields));
        }
        return new Resolved(member, payer, method, account, check);
    }

    /** Al menos uno y sin repetidos. */
    private static boolean isValidSelection(List<Long> chargeIds) {
        return chargeIds != null && !chargeIds.isEmpty() && chargeIds.stream().noneMatch(Objects::isNull)
                && new HashSet<>(chargeIds).size() == chargeIds.size();
    }

    private static void checkMethodAndAccount(PaymentMethodResponse method, FinancialAccount account) {
        if (!method.isActive()) {
            throw problem(409, "El medio de pago está desactivado", "PAYMENT_METHOD_INACTIVE");
        }
        if (!account.isActive()) {
            throw problem(409, "La cuenta está desactivada", "FINANCIAL_ACCOUNT_INACTIVE");
        }
        if (!method.accepts(account.getAccountType())) {
            // Puede ser null: un medio sin restricción que se quiso llevar a la cartera de cheques.
            throw new ApiException(new ApiProblem(409, "El medio de pago no admite una cuenta de ese tipo",
                    "ACCOUNT_TYPE_MISMATCH",
                    Collections.singletonMap("expectedType", method.financialAccountType())));
        }
    }

    /** Un cobro lleva un solo cheque, así que tiene que cubrirlo exacto. */
    private static void requireSameAmount(NewCheck check, BigDecimal total) {
        BigDecimal difference = total.subtract(check.amount());
        if (difference.signum() != 0) {
            // Positiva si al cheque le falta, negativa si le sobra.
            throw new ApiException(new ApiProblem(400, "El importe del cheque no coincide con el total del pago",
                    "CHECK_AMOUNT_MISMATCH", Map.of("totalAmount", total, "difference", difference)));
        }
    }

    /** Rechaza el cobro entero si alguno cumple la condición, y dice cuáles. */
    private static void rejectAny(List<LockedCharge> charges, Predicate<LockedCharge> condition, String title,
                                  String code) {
        List<Long> ids = charges.stream().filter(condition).map(LockedCharge::id).toList();
        if (!ids.isEmpty()) {
            throw new ApiException(new ApiProblem(409, title, code, Map.of("chargeIds", ids)));
        }
    }

    /** El correo del pagador o, si no hay pagador o no tiene, el del socio; {@code null} si ninguno tiene. */
    private static String receiptAddress(Payer payer, PayingMember member) {
        if (payer != null && payer.email() != null && !payer.email().isBlank()) {
            return payer.email().strip();
        }
        return member.email() == null || member.email().isBlank() ? null : member.email().strip();
    }

    /** Los datos con que el proceso que envía arma el correo. */
    private static Map<String, Object> receiptPayload(PaymentResponse payment, PayingMember member) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("receiptNumber", payment.receiptNumber());
        payload.put("paidOn", payment.paidOn().toString());
        payload.put("payer", payment.payer() == null ? null : fullName(payment.payer()));
        payload.put("member", member.lastName() + ", " + member.firstName());
        payload.put("memberNumber", member.memberNumber());
        payload.put("charges", payment.charges().stream()
                .map(charge -> Map.of("description", charge.description(), "amount", charge.amount()))
                .toList());
        payload.put("totalAmount", payment.totalAmount());
        payload.put("paymentMethod", payment.paymentMethod().name());
        payload.put("check", payment.check() == null ? null
                : Map.of("number", payment.check().number(), "bank", payment.check().bank(),
                        "amount", payment.check().amount()));
        payload.put("receivedBy", fullName(payment.receivedBy()));
        return payload;
    }

    private static String fullName(PersonReference person) {
        return person.lastName() + ", " + person.firstName();
    }

    private static ApiException problem(int status, String title, String code) {
        return new ApiException(ApiProblem.of(status, title, code));
    }

    /**
     * Lo que el pedido nombra, ya leído.
     *
     * @param member {@code null} si no existe
     * @param payer  {@code null} si no se indicó
     * @param check  {@code null} si la cuenta no es de cartera
     */
    private record Resolved(PayingMember member, Payer payer, PaymentMethodResponse method,
                            FinancialAccount account, NewCheck check) {
    }
}
