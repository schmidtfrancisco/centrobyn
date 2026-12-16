package ar.org.centroblancoynegro.gestion.charges;

import ar.org.centroblancoynegro.gestion.billableconcepts.ChargeType;
import ar.org.centroblancoynegro.gestion.charges.ChargeIssueDtos.DisciplineReference;
import ar.org.centroblancoynegro.gestion.charges.ChargeIssueDtos.GroupReference;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Types;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Lo que la emisión a un socio lee de sus inscripciones y sus cargos, y la escritura de los nuevos. */
@Repository
public class ChargeIssueRepository {

    /** Todas, también las cerradas. */
    private static final String ENROLLMENTS = """
            SELECT e.id, e.concept_id, e.enrolled_on, e.ended_on,
                   g.id AS group_id, g.name AS group_name, d.id AS discipline_id, d.name AS discipline_name,
                   (SELECT string_agg(gbm.month::text, ',') FROM group_billing_months gbm
                    WHERE gbm.discipline_group_id = g.id) AS billing_months
            FROM enrollments e
            JOIN discipline_groups g ON g.id = e.discipline_group_id
            JOIN disciplines d ON d.id = g.discipline_id
            WHERE e.member_id = :memberId
            ORDER BY lower(d.name), lower(g.name), e.id
            """;

    /**
     * Por grupo y no por inscripción: quien se dio de baja y volvió en el mismo
     * mes tiene dos inscripciones, pero un solo cargo del grupo.
     */
    private static final String ISSUED = """
            SELECT c.billing_period_id, e.discipline_group_id
            FROM charges c
            LEFT JOIN enrollments e ON e.id = c.enrollment_id
            WHERE c.member_id = :memberId
              AND c.billing_period_id IN (:periodIds)
              AND c.charge_type IN ('MEMBERSHIP', 'ACTIVITY')
              AND c.status <> 'CANCELLED'
            """;

    private static final String USABLE_ACCOUNTS = """
            SELECT id FROM accounts WHERE id IN (:ids) AND is_active AND is_postable
            """;

    private static final String INSERT = """
            INSERT INTO charges (billing_period_id, member_id, billed_to_person_id, charge_type, enrollment_id,
                                 concept_id, description, amount, income_account_id, due_date)
            VALUES (:periodId, :memberId, :billedTo, :chargeType::charge_type, :enrollmentId,
                    :conceptId, :description, :amount, :accountId, :dueDate)
            RETURNING id
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public ChargeIssueRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<MemberEnrollment> findEnrollments(int memberId) {
        return jdbc.query(ENROLLMENTS, Map.of("memberId", memberId), (rs, row) -> {
            Date endedOn = rs.getDate("ended_on");
            return new MemberEnrollment(
                    rs.getLong("id"),
                    rs.getObject("concept_id", Integer.class),
                    rs.getDate("enrolled_on").toLocalDate(),
                    endedOn == null ? null : endedOn.toLocalDate(),
                    new GroupReference(rs.getInt("group_id"), rs.getString("group_name"),
                            new DisciplineReference(rs.getInt("discipline_id"), rs.getString("discipline_name"))),
                    months(rs.getString("billing_months")));
        });
    }

    private static Set<Integer> months(String list) {
        Set<Integer> months = new HashSet<>();
        if (list != null) {
            for (String month : list.split(",")) {
                months.add(Integer.valueOf(month));
            }
        }
        return months;
    }

    /** Las cuotas y actividades ya emitidas y sin anular del socio en esos períodos. */
    public Set<Issued> findIssued(int memberId, Collection<Integer> periodIds) {
        if (periodIds.isEmpty()) {
            return new HashSet<>();
        }
        return new HashSet<>(jdbc.query(ISSUED, Map.of("memberId", memberId, "periodIds", periodIds),
                (rs, row) -> new Issued(rs.getInt("billing_period_id"),
                        rs.getObject("discipline_group_id", Integer.class))));
    }

    /** Las que se pueden imputar: activas e imputables. */
    public Set<Integer> findUsableAccounts(Collection<Integer> ids) {
        return ids.isEmpty() ? Set.of()
                : new HashSet<>(jdbc.queryForList(USABLE_ACCOUNTS, Map.of("ids", ids), Integer.class));
    }

    /** Nace pendiente y sin pago. */
    public long insert(NewCharge charge) {
        Long id = jdbc.queryForObject(INSERT, new MapSqlParameterSource()
                .addValue("periodId", charge.periodId())
                .addValue("memberId", charge.memberId())
                .addValue("billedTo", charge.billedToPersonId())
                .addValue("chargeType", charge.chargeType().name())
                .addValue("enrollmentId", charge.enrollmentId(), Types.BIGINT)
                .addValue("conceptId", charge.conceptId())
                .addValue("description", charge.description())
                .addValue("amount", charge.amount())
                .addValue("accountId", charge.incomeAccountId())
                .addValue("dueDate", charge.dueDate(), Types.DATE), Long.class);
        if (id == null) {
            throw new IllegalStateException("El cargo no devolvió su id");
        }
        return id;
    }

    /**
     * @param conceptId     la tarifa fija; {@code null} si no tiene
     * @param endedOn       {@code null} si no tiene fecha de baja
     * @param billingMonths los meses en que se cobra el grupo, de 1 a 12
     */
    public record MemberEnrollment(Long id, Integer conceptId, LocalDate enrolledOn, LocalDate endedOn,
                                   GroupReference group, Set<Integer> billingMonths) {

        /** La que termina hoy ya está cerrada. */
        boolean isActive(LocalDate today) {
            return endedOn == null || endedOn.isAfter(today);
        }

        /** El mes de la inscripción y el de la baja se cobran enteros. */
        boolean covers(YearMonth month) {
            return !month.isBefore(YearMonth.from(enrolledOn))
                    && (endedOn == null || !month.isAfter(YearMonth.from(endedOn)));
        }
    }

    /** @param groupId {@code null}: la cuota societaria */
    public record Issued(int periodId, Integer groupId) {
    }

    /** @param dueDate {@code null}: rige el del período */
    public record NewCharge(int periodId, int memberId, int billedToPersonId, ChargeType chargeType,
                            Long enrollmentId, int conceptId, String description, BigDecimal amount,
                            int incomeAccountId, LocalDate dueDate) {
    }
}
