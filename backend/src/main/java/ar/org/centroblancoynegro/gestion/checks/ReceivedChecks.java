package ar.org.centroblancoynegro.gestion.checks;

import ar.org.centroblancoynegro.gestion.checks.CheckDtos.CheckRequest;
import ar.org.centroblancoynegro.gestion.checks.CheckDtos.CheckResponse;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiProblem;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Los cheques que recibe el club: qué datos se aceptan y cómo entran en la
 * cartera. No abre transacciones: participa de la de quien lo llama.
 */
@Service
public class ReceivedChecks {

    /** Pasados estos días desde la fecha de pago, el banco ya no lo acepta. */
    static final int EXPIRATION_DAYS = 30;

    private static final int NUMBER_MAX = 30;
    private static final int BANK_MAX = 80;
    private static final int ISSUER_NAME_MAX = 120;
    /** Lo que entra en la base: diez cifras enteras y dos decimales. */
    private static final int AMOUNT_INTEGER_DIGITS = 10;
    private static final int AMOUNT_DECIMALS = 2;

    private final CheckRepository checks;
    private final Clock clock;

    public ReceivedChecks(CheckRepository checks, Clock clock) {
        this.checks = checks;
        this.clock = clock;
    }

    /** Los datos como se guardan: sin espacios sobrantes y el CUIT sin guiones. */
    public static NewCheck clean(CheckRequest request) {
        String bank = clean(request.bank());
        String taxId = clean(request.issuerTaxId());
        return new NewCheck(clean(request.number()), bank == null ? null : bank.replaceAll("\\s+", " "),
                request.amount(), request.issueDate(), request.dueDate(),
                Boolean.TRUE.equals(request.isElectronic()), clean(request.issuerName()),
                taxId == null ? null : taxId.replace("-", ""));
    }

    /** Los campos que faltan o no sirven, con el nombre que tienen en el pedido. */
    public static List<String> invalidFields(NewCheck check) {
        List<String> fields = new ArrayList<>();
        if (check.number() == null || check.number().length() > NUMBER_MAX) {
            fields.add("number");
        }
        if (check.bank() == null || check.bank().length() > BANK_MAX) {
            fields.add("bank");
        }
        if (!isValidAmount(check.amount())) {
            fields.add("amount");
        }
        if (check.issueDate() == null) {
            fields.add("issueDate");
        }
        if (check.dueDate() == null) {
            fields.add("dueDate");
        }
        if (check.issuerName() != null && check.issuerName().length() > ISSUER_NAME_MAX) {
            fields.add("issuerName");
        }
        if (check.issuerTaxId() != null && !check.issuerTaxId().matches("[0-9]{11}")) {
            fields.add("issuerTaxId");
        }
        return fields;
    }

    /**
     * Las fechas de un cheque que se está recibiendo. El vencimiento se cuenta
     * desde hoy en el club. Uno muy diferido se acepta: la pantalla lo advierte.
     */
    public void requireAcceptableDates(NewCheck check) {
        if (check.dueDate().isBefore(check.issueDate())) {
            throw new ApiException(ApiProblem.of(400, "La fecha de pago del cheque es anterior a la de emisión",
                    "CHECK_DUE_BEFORE_ISSUE"));
        }
        if (check.dueDate().isBefore(LocalDate.now(clock).minusDays(EXPIRATION_DAYS))) {
            throw new ApiException(new ApiProblem(400, "El cheque está vencido", "CHECK_EXPIRED",
                    Map.of("dueDate", check.dueDate())));
        }
    }

    /** Uno anulado no cuenta: se puede volver a cargar. */
    public void requireNotRegistered(NewCheck check) {
        if (checks.existsReceived(check.bank(), check.number())) {
            throw duplicate();
        }
    }

    /** Queda en cartera y asociado a ese pago. */
    public CheckResponse registerFromPayment(NewCheck check, long paymentId, int userId) {
        long id;
        try {
            id = checks.insertFromPayment(check, paymentId, userId);
        } catch (DataIntegrityViolationException exception) {
            // Otro cobro simultáneo registró el mismo cheque después de la verificación.
            if (String.valueOf(exception.getMostSpecificCause().getMessage()).contains("ux_checks_received")) {
                throw duplicate();
            }
            throw exception;
        }
        return new CheckResponse(id, check.number(), check.bank(), check.amount(), check.issueDate(),
                check.dueDate(), check.electronic(), check.issuerName(), check.issuerTaxId(),
                CheckStatus.IN_PORTFOLIO);
    }

    private static boolean isValidAmount(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) {
            return false;
        }
        BigDecimal exact = amount.stripTrailingZeros();
        return exact.scale() <= AMOUNT_DECIMALS && exact.precision() - exact.scale() <= AMOUNT_INTEGER_DIGITS;
    }

    private static ApiException duplicate() {
        return new ApiException(ApiProblem.of(409, "Ese cheque ya está registrado", "DUPLICATE_CHECK"));
    }

    private static String clean(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    /**
     * Un cheque por registrar.
     *
     * @param issuerTaxId solo los dígitos, o {@code null}
     */
    public record NewCheck(String number, String bank, BigDecimal amount, LocalDate issueDate, LocalDate dueDate,
                           boolean electronic, String issuerName, String issuerTaxId) {
    }
}
