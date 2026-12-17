package ar.org.centroblancoynegro.gestion.payments;

import ar.org.centroblancoynegro.gestion.charges.ChargeStatus;
import ar.org.centroblancoynegro.gestion.charges.DebitLock;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Types;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Lo que un cobro lee del socio, del pagador y de los cargos, y lo que escribe. */
@Repository
public class PaymentRepository {

    private static final String MEMBER = """
            SELECT m.member_number, p.first_name, p.last_name, p.email
            FROM members m
            JOIN people p ON p.id = m.person_id
            WHERE m.id = :id
            """;

    private static final String PERSON = "SELECT id, first_name, last_name, email FROM people WHERE id = :id";

    private static final String COUNT_OWN = """
            SELECT count(*) FROM charges WHERE member_id = :memberId AND id IN (:ids)
            """;

    /** Siempre en el orden de los id: dos cobros que comparten cargos no se traban entre sí. */
    private static final String LOCK_CHARGES = """
            SELECT id FROM charges WHERE id IN (:ids) ORDER BY id FOR UPDATE
            """;

    private static final String CHARGES = """
            SELECT c.id, c.description, c.amount, c.status::text AS status,
                   %s AS in_debit
            FROM charges c
            JOIN billing_periods bp ON bp.id = c.billing_period_id
            WHERE c.id IN (:ids)
            ORDER BY bp.year, bp.month, c.id
            """.formatted(DebitLock.CONDITION);

    private static final String INSERT = """
            INSERT INTO payments (receipt_number, payer_person_id, payment_method_id, financial_account_id,
                                  paid_on, total_amount, received_by_user_id)
            VALUES (:receiptNumber, :payerId, :methodId, :accountId, :paidOn, :total, :receivedBy)
            RETURNING id
            """;

    private static final String MARK_PAID = """
            UPDATE charges SET status = 'PAID', payment_id = :paymentId
            WHERE id IN (:ids) AND status = 'PENDING'
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public PaymentRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Activo o dado de baja. */
    public Optional<PayingMember> findMember(int id) {
        return jdbc.query(MEMBER, Map.of("id", id), (rs, row) -> new PayingMember(
                rs.getInt("member_number"), rs.getString("first_name"), rs.getString("last_name"),
                rs.getString("email"))).stream().findFirst();
    }

    public Optional<Payer> findPerson(int id) {
        return jdbc.query(PERSON, Map.of("id", id), (rs, row) -> new Payer(
                rs.getInt("id"), rs.getString("first_name"), rs.getString("last_name"),
                rs.getString("email"))).stream().findFirst();
    }

    /** Si todos existen y son de ese socio. {@code chargeIds} no tiene repetidos. */
    public boolean allBelongTo(int memberId, Collection<Long> chargeIds) {
        Integer own = jdbc.queryForObject(COUNT_OWN, Map.of("memberId", memberId, "ids", chargeIds), Integer.class);
        return own != null && own == chargeIds.size();
    }

    /**
     * Los cargos, del período más viejo al más reciente, bloqueados hasta el final
     * de la transacción. Se leen después de bloquearlos: si otro cobro los tenía,
     * se ve cómo quedaron.
     */
    public List<LockedCharge> lockCharges(Collection<Long> chargeIds) {
        Map<String, Object> params = Map.of("ids", chargeIds);
        jdbc.queryForList(LOCK_CHARGES, params, Long.class);
        return jdbc.query(CHARGES, params, (rs, row) -> new LockedCharge(
                rs.getLong("id"), rs.getString("description"), rs.getBigDecimal("amount"),
                ChargeStatus.valueOf(rs.getString("status")), rs.getBoolean("in_debit")));
    }

    public long insert(NewPayment payment) {
        Long id = jdbc.queryForObject(INSERT, new MapSqlParameterSource()
                .addValue("receiptNumber", payment.receiptNumber())
                .addValue("payerId", payment.payerPersonId(), Types.INTEGER)
                .addValue("methodId", payment.paymentMethodId())
                .addValue("accountId", payment.financialAccountId())
                .addValue("paidOn", payment.paidOn())
                .addValue("total", payment.totalAmount())
                .addValue("receivedBy", payment.receivedByUserId()), Long.class);
        if (id == null) {
            throw new IllegalStateException("El pago no devolvió su id");
        }
        return id;
    }

    /** Solo cambia el estado y el pago: el importe, el concepto y a quién se reclama quedan como estaban. */
    public void markPaid(long paymentId, Collection<Long> chargeIds) {
        int updated = jdbc.update(MARK_PAID, Map.of("paymentId", paymentId, "ids", chargeIds));
        if (updated != chargeIds.size()) {
            throw new IllegalStateException("No se pudieron marcar como pagados todos los cargos");
        }
    }

    /** El socio al que se le cobra. */
    public record PayingMember(int memberNumber, String firstName, String lastName, String email) {
    }

    /** A nombre de quién sale el recibo. */
    public record Payer(Integer id, String firstName, String lastName, String email) {
    }

    public record LockedCharge(Long id, String description, BigDecimal amount, ChargeStatus status,
                               boolean inDebit) {
    }

    public record NewPayment(String receiptNumber, Integer payerPersonId, int paymentMethodId,
                             int financialAccountId, LocalDate paidOn, BigDecimal totalAmount,
                             int receivedByUserId) {
    }
}
