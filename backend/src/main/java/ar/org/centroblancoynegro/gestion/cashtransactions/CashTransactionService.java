package ar.org.centroblancoynegro.gestion.cashtransactions;

import ar.org.centroblancoynegro.gestion.accountingperiods.AccountingPeriods;
import ar.org.centroblancoynegro.gestion.accounts.Account;
import ar.org.centroblancoynegro.gestion.accounts.AccountRepository;
import ar.org.centroblancoynegro.gestion.accounts.AccountType;
import ar.org.centroblancoynegro.gestion.auth.AuthenticatedUser;
import ar.org.centroblancoynegro.gestion.cashtransactions.CashTransactionDtos.AccountReference;
import ar.org.centroblancoynegro.gestion.cashtransactions.CashTransactionDtos.CreateRequest;
import ar.org.centroblancoynegro.gestion.cashtransactions.CashTransactionDtos.CreatedTransaction;
import ar.org.centroblancoynegro.gestion.cashtransactions.CashTransactionDtos.Direction;
import ar.org.centroblancoynegro.gestion.cashtransactions.CashTransactionDtos.Document;
import ar.org.centroblancoynegro.gestion.cashtransactions.CashTransactionDtos.NamedReference;
import ar.org.centroblancoynegro.gestion.cashtransactions.CashTransactionDtos.ThirdPartyReference;
import ar.org.centroblancoynegro.gestion.financialaccounts.FinancialAccount;
import ar.org.centroblancoynegro.gestion.financialaccounts.FinancialAccountRepository;
import ar.org.centroblancoynegro.gestion.financialaccounts.FinancialAccountType;
import ar.org.centroblancoynegro.gestion.paymentmethods.PaymentMethodRepository;
import ar.org.centroblancoynegro.gestion.paymentmethods.PaymentMethodResponse;
import ar.org.centroblancoynegro.gestion.thirdparties.ThirdParty;
import ar.org.centroblancoynegro.gestion.thirdparties.ThirdPartyRepository;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiExceptionHandler;
import ar.org.centroblancoynegro.gestion.web.ApiProblem;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
public class CashTransactionService {

    private static final BigDecimal MAX_AMOUNT = new BigDecimal("9999999999.99");

    private final CashTransactionRepository transactions;
    private final AccountingPeriods periods;
    private final AccountRepository accounts;
    private final FinancialAccountRepository financialAccounts;
    private final PaymentMethodRepository methods;
    private final ThirdPartyRepository thirdParties;
    private final Clock clock;

    public CashTransactionService(CashTransactionRepository transactions, AccountingPeriods periods,
                                  AccountRepository accounts, FinancialAccountRepository financialAccounts,
                                  PaymentMethodRepository methods, ThirdPartyRepository thirdParties, Clock clock) {
        this.transactions = transactions;
        this.periods = periods;
        this.accounts = accounts;
        this.financialAccounts = financialAccounts;
        this.methods = methods;
        this.thirdParties = thirdParties;
        this.clock = clock;
    }

    @Transactional
    public CreatedTransaction create(CreateRequest raw, AuthenticatedUser user) {
        CreateRequest request = clean(raw);
        Account result = request.resultAccountId() == null ? null
                : accounts.findByIdForShare(request.resultAccountId()).orElse(null);
        PaymentMethodResponse method = request.paymentMethodId() == null ? null
                : methods.findByIdForShare(request.paymentMethodId()).orElse(null);
        FinancialAccount financial = request.financialAccountId() == null ? null
                : financialAccounts.findByIdForShare(request.financialAccountId()).orElse(null);
        ThirdParty third = request.thirdPartyId() == null ? null
                : thirdParties.findByIdForShare(request.thirdPartyId()).orElse(null);

        validateFields(request, result, method, financial, third);
        if (request.date().isAfter(LocalDate.now(clock))) {
            throw problem(400, "La fecha del movimiento es posterior a hoy", "FUTURE_TRANSACTION_DATE");
        }
        if (request.document() != null && request.document().date().isAfter(request.date())) {
            throw problem(400, "La fecha del comprobante es posterior a la del gasto", "DOCUMENT_DATE_AFTER_TRANSACTION");
        }
        periods.requireOpen(request.date());
        requireResultAccount(result, request.direction());
        requireCompatiblePayment(method, financial);
        if (third != null && !third.isActive()) {
            throw problem(409, "El tercero está desactivado", "THIRD_PARTY_INACTIVE");
        }

        var saved = transactions.insert(request, user.getId(), clock.instant());
        return new CreatedTransaction(saved.id(), request.direction(), request.date(), request.description(),
                request.amount().setScale(2), saved.status(),
                new AccountReference(result.getId(), result.getNumberCode(), result.getName()),
                new NamedReference(financial.getId(), financial.getName()), new NamedReference(method.id(), method.name()),
                third == null ? null : new ThirdPartyReference(third.getId(), third.getLegalName()),
                request.thirdPartyName(), request.document(),
                new NamedReference(user.getId(), user.getFirstName() + " " + user.getLastName()), saved.createdAt());
    }

    private static CreateRequest clean(CreateRequest raw) {
        Document document = raw.document();
        return new CreateRequest(raw.direction(), raw.date(), cleanText(raw.description()), raw.amount(),
                raw.resultAccountId(), raw.financialAccountId(), raw.paymentMethodId(), raw.thirdPartyId(),
                cleanText(raw.thirdPartyName()), document == null ? null
                        : new Document(document.type(), cleanText(document.number()), document.date()));
    }

    private static String cleanText(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }

    private static void validateFields(CreateRequest request, Account result, PaymentMethodResponse method,
                                       FinancialAccount financial, ThirdParty third) {
        List<String> fields = new ArrayList<>();
        if (request.direction() == null) fields.add("direction");
        if (request.date() == null) fields.add("date");
        if (request.description() == null || tooLong(request.description(), 200)) fields.add("description");
        BigDecimal amount = request.amount();
        if (amount == null || amount.signum() <= 0 || amount.compareTo(MAX_AMOUNT) > 0
                || amount.stripTrailingZeros().scale() > 2) fields.add("amount");
        if (result == null) fields.add("resultAccountId");
        if (financial == null) fields.add("financialAccountId");
        if (method == null) fields.add("paymentMethodId");
        if (request.thirdPartyId() != null && third == null) fields.add("thirdPartyId");
        if ((request.thirdPartyId() != null && request.thirdPartyName() != null)
                || tooLong(request.thirdPartyName(), 120)) fields.add("thirdPartyName");
        if ((method != null && method.financialAccountType() == FinancialAccountType.CHECKS)
                || (financial != null && financial.getAccountType() == FinancialAccountType.CHECKS)) fields.add("check");
        validateDocument(request.direction(), request.document(), fields);
        if (!fields.isEmpty()) {
            throw new ApiException(ApiExceptionHandler.validationError(fields));
        }
    }

    private static void validateDocument(Direction direction, Document document, List<String> fields) {
        if (document == null) {
            return;
        }
        if (direction == Direction.INCOME) {
            fields.add("document");
            return;
        }
        if (document.type() == null) fields.add("document.type");
        if (document.number() == null || tooLong(document.number(), 30)) fields.add("document.number");
        if (document.date() == null) fields.add("document.date");
    }

    private static boolean tooLong(String text, int maximum) {
        return text != null && text.codePointCount(0, text.length()) > maximum;
    }

    private static void requireResultAccount(Account result, Direction direction) {
        if (!result.isActive()) {
            throw invalidAccount("La cuenta del plan está desactivada", "INACTIVE");
        }
        if (!result.isPostable()) {
            throw invalidAccount("La cuenta del plan no es imputable", "NOT_POSTABLE");
        }
        if (direction == Direction.EXPENSE && result.getAccountType() != AccountType.EXPENSE) {
            throw invalidAccount("La cuenta del plan tiene que ser de gasto", "NOT_EXPENSE");
        }
        if (direction == Direction.INCOME && result.getAccountType() != AccountType.INCOME) {
            throw invalidAccount("La cuenta del plan tiene que ser de ingreso", "NOT_INCOME");
        }
    }

    private static void requireCompatiblePayment(PaymentMethodResponse method, FinancialAccount account) {
        if (!method.isActive()) {
            throw problem(409, "El medio de pago está desactivado", "PAYMENT_METHOD_INACTIVE");
        }
        if (!account.isActive()) {
            throw problem(409, "La cuenta financiera está desactivada", "FINANCIAL_ACCOUNT_INACTIVE");
        }
        if (!method.accepts(account.getAccountType())) {
            throw new ApiException(new ApiProblem(409, "El medio de pago no admite una cuenta de ese tipo",
                    "ACCOUNT_TYPE_MISMATCH", Map.of("expectedType", method.financialAccountType())));
        }
    }

    private static ApiException invalidAccount(String title, String reason) {
        return new ApiException(new ApiProblem(409, title, "INVALID_ACCOUNT", Map.of("reason", reason)));
    }

    private static ApiException problem(int status, String title, String code) {
        return new ApiException(ApiProblem.of(status, title, code));
    }
}
