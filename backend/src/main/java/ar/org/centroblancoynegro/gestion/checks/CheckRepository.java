package ar.org.centroblancoynegro.gestion.checks;

import ar.org.centroblancoynegro.gestion.checks.ReceivedChecks.NewCheck;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Types;
import java.util.Map;

/** Los cheques ({@code checks}). */
@Repository
public class CheckRepository {

    /** Con la misma condición que el índice {@code ux_checks_received}. */
    private static final String EXISTS_RECEIVED = """
            SELECT EXISTS (
                SELECT 1 FROM checks
                WHERE bank_name = :bank AND check_number = :number
                  AND direction = 'RECEIVED' AND status <> 'CANCELLED')
            """;

    private static final String INSERT_FROM_PAYMENT = """
            INSERT INTO checks (direction, check_number, bank_name, amount, issue_date, due_date, is_electronic,
                                issuer_name, issuer_tax_id, payment_id, status, created_by_user_id)
            VALUES ('RECEIVED', :number, :bank, :amount, :issueDate, :dueDate, :electronic,
                    :issuerName, :issuerTaxId, :paymentId, 'IN_PORTFOLIO', :createdBy)
            RETURNING id
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public CheckRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Si ya se recibió ese cheque y no está anulado. */
    public boolean existsReceived(String bank, String number) {
        return Boolean.TRUE.equals(jdbc.queryForObject(EXISTS_RECEIVED, Map.of("bank", bank, "number", number),
                Boolean.class));
    }

    /** Lo deja en cartera, con el pago como único origen. */
    public long insertFromPayment(NewCheck check, long paymentId, int createdByUserId) {
        Long id = jdbc.queryForObject(INSERT_FROM_PAYMENT, new MapSqlParameterSource()
                .addValue("number", check.number())
                .addValue("bank", check.bank())
                .addValue("amount", check.amount())
                .addValue("issueDate", check.issueDate())
                .addValue("dueDate", check.dueDate())
                .addValue("electronic", check.electronic())
                .addValue("issuerName", check.issuerName(), Types.VARCHAR)
                .addValue("issuerTaxId", check.issuerTaxId(), Types.VARCHAR)
                .addValue("paymentId", paymentId)
                .addValue("createdBy", createdByUserId), Long.class);
        if (id == null) {
            throw new IllegalStateException("El cheque no devolvió su id");
        }
        return id;
    }
}
