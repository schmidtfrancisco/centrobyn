package ar.org.centroblancoynegro.gestion.charges;

import ar.org.centroblancoynegro.gestion.charges.ChargeDtos.BilledTo;
import ar.org.centroblancoynegro.gestion.charges.ChargeDtos.HistoryCharge;
import ar.org.centroblancoynegro.gestion.charges.ChargeDtos.PendingCharge;
import ar.org.centroblancoynegro.gestion.charges.ChargeDtos.Period;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Los cargos de un socio ({@code charges.member_id}), no los que quedan a su
 * nombre como responsable de otro. Pendientes e histórico son dos consultas
 * sobre el índice {@code (member_id, status)}. Solo lectura.
 */
@Repository
public class MemberChargeQueryRepository {

    /** Todos, sin paginar: son deuda viva. Del período más viejo al más reciente. */
    private static final String PENDING = """
            SELECT c.id, bp.year, bp.month, c.description, c.amount,
                   COALESCE(c.due_date, bp.due_date) AS due_date,
                   %s AS in_debit
            FROM charges c
            JOIN billing_periods bp ON bp.id = c.billing_period_id
            WHERE c.member_id = :memberId
              AND c.status = 'PENDING'
            ORDER BY bp.year, bp.month, c.id
            """.formatted(DebitLock.CONDITION);

    /** Pagados y anulados. El orden ({@code %s}) se completa con ASC o DESC, nunca con lo que manda el cliente. */
    private static final String HISTORY = """
            SELECT c.id, bp.year, bp.month, c.description, c.amount, c.status::text AS status,
                   p.paid_on, c.payment_id, c.cancelled_on, c.cancelled_reason
            FROM charges c
            JOIN billing_periods bp ON bp.id = c.billing_period_id
            LEFT JOIN payments p ON p.id = c.payment_id
            WHERE c.member_id = :memberId
              AND c.status IN ('PAID', 'CANCELLED')
            ORDER BY bp.year %1$s, bp.month %1$s, c.id %1$s
            LIMIT :limit OFFSET :offset
            """;

    private static final String HISTORY_COUNT = """
            SELECT COUNT(*)
            FROM charges c
            WHERE c.member_id = :memberId
              AND c.status IN ('PAID', 'CANCELLED')
            """;

    private static final String OLDEST_OVERDUE_DATES = """
            SELECT c.member_id, MIN(COALESCE(c.due_date, bp.due_date)) AS oldest_due_date
            FROM charges c
            JOIN billing_periods bp ON bp.id = c.billing_period_id
            WHERE c.member_id IN (:memberIds)
              AND c.status = 'PENDING'
              AND COALESCE(c.due_date, bp.due_date) < :today
            GROUP BY c.member_id
            """;

    private static final String MEMBER = """
            SELECT p.id AS person_id, p.first_name, p.last_name, p.birth_date
            FROM members m
            JOIN people p ON p.id = m.person_id
            WHERE m.id = :memberId
            """;

    private static final String PRIMARY_GUARDIAN = """
            SELECT p.id, p.first_name, p.last_name, mg.relationship
            FROM member_guardians mg
            JOIN people p ON p.id = mg.guardian_person_id
            WHERE mg.member_id = :memberId
              AND mg.is_primary
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public MemberChargeQueryRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<PendingCharge> pending(int memberId) {
        return jdbc.query(PENDING, Map.of("memberId", memberId), (rs, row) -> new PendingCharge(
                rs.getLong("id"),
                period(rs),
                rs.getString("description"),
                rs.getBigDecimal("amount"),
                rs.getDate("due_date").toLocalDate(),
                rs.getBoolean("in_debit")));
    }

    Map<Integer, LocalDate> oldestOverdueDates(Set<Integer> memberIds, LocalDate today) {
        return jdbc.query(OLDEST_OVERDUE_DATES, Map.of("memberIds", memberIds, "today", today), rs -> {
            Map<Integer, LocalDate> dates = new HashMap<>();
            while (rs.next()) {
                dates.put(rs.getInt("member_id"), rs.getObject("oldest_due_date", LocalDate.class));
            }
            return dates;
        });
    }

    public List<HistoryCharge> history(int memberId, boolean ascending, int page, int size) {
        Map<String, Object> params = Map.of(
                "memberId", memberId,
                "limit", size,
                "offset", (long) page * size);
        return jdbc.query(HISTORY.formatted(ascending ? "ASC" : "DESC"), params, (rs, row) -> {
            long paymentId = rs.getLong("payment_id");
            boolean unpaid = rs.wasNull();
            return new HistoryCharge(
                    rs.getLong("id"),
                    period(rs),
                    rs.getString("description"),
                    rs.getBigDecimal("amount"),
                    ChargeStatus.valueOf(rs.getString("status")),
                    localDate(rs, "paid_on"),
                    unpaid ? null : paymentId,
                    localDate(rs, "cancelled_on"),
                    rs.getString("cancelled_reason"));
        });
    }

    public long countHistory(int memberId) {
        Long count = jdbc.queryForObject(HISTORY_COUNT, Map.of("memberId", memberId), Long.class);
        return count == null ? 0 : count;
    }

    /** Lo que hace falta saber del socio para decidir a quién se le reclama. */
    public record MemberRow(Integer personId, String firstName, String lastName, LocalDate birthDate) {
    }

    /** Vacío si el socio no existe. La fecha de nacimiento puede no estar cargada. */
    public Optional<MemberRow> member(int memberId) {
        return jdbc.query(MEMBER, Map.of("memberId", memberId),
                        (rs, row) -> new MemberRow(
                                rs.getInt("person_id"),
                                rs.getString("first_name"),
                                rs.getString("last_name"),
                                localDate(rs, "birth_date")))
                .stream().findFirst();
    }

    public Optional<BilledTo> primaryGuardian(int memberId) {
        return jdbc.query(PRIMARY_GUARDIAN, Map.of("memberId", memberId), (rs, row) -> new BilledTo(
                        rs.getInt("id"),
                        rs.getString("first_name"),
                        rs.getString("last_name"),
                        rs.getString("relationship")))
                .stream().findFirst();
    }

    private static Period period(ResultSet rs) throws SQLException {
        return new Period(rs.getInt("year"), rs.getInt("month"));
    }

    private static LocalDate localDate(ResultSet rs, String column) throws SQLException {
        Date date = rs.getDate(column);
        return date == null ? null : date.toLocalDate();
    }
}
