package ar.org.centroblancoynegro.gestion.billingperiods;

import ar.org.centroblancoynegro.gestion.billableconcepts.ChargeType;
import ar.org.centroblancoynegro.gestion.charges.ChargeDescriptions;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@Repository
class BillingGenerationRepository {

    // Se conservan los socios sin cargos candidatos para verificar la reclasificación de todos los activos.
    private static final String CANDIDATES = """
            WITH active_members AS (
                SELECT m.id, m.member_number, m.person_id, m.member_category_id, m.category_overridden,
                       concat(p.last_name, ', ', p.first_name) AS member_name, p.birth_date,
                       mc.name AS category_name, mc.min_age, mc.max_age, mc.income_account_id,
                       mg.guardian_person_id
                FROM members m
                JOIN people p ON p.id = m.person_id
                JOIN member_categories mc ON mc.id = m.member_category_id
                LEFT JOIN member_guardians mg ON mg.member_id = m.id AND mg.is_primary
                WHERE m.status = 'ACTIVE'
            ), candidates AS (
                SELECT m.id AS member_id, NULL::bigint AS enrollment_id, c.id AS concept_id,
                       m.income_account_id, NULL::text AS discipline_name, NULL::text AS group_name
                FROM active_members m
                JOIN billable_concepts c ON c.member_category_id = m.member_category_id
                    AND c.charge_type = 'MEMBERSHIP' AND c.is_default AND c.is_active
                UNION ALL
                SELECT m.id, e.id, coalesce(fixed.id, rate.id, fallback.id),
                       g.income_account_id, d.name, g.name
                FROM active_members m
                JOIN enrollments e ON e.member_id = m.id
                JOIN discipline_groups g ON g.id = e.discipline_group_id
                JOIN disciplines d ON d.id = g.discipline_id
                JOIN group_billing_months gbm ON gbm.discipline_group_id = g.id AND gbm.month = :month
                LEFT JOIN billable_concepts fixed ON fixed.id = e.concept_id AND fixed.is_active
                    AND fixed.charge_type = 'ACTIVITY' AND fixed.discipline_group_id = g.id
                LEFT JOIN billable_concepts rate ON rate.discipline_group_id = g.id AND rate.is_active
                    AND rate.charge_type = 'ACTIVITY' AND rate.member_category_id = m.member_category_id
                LEFT JOIN billable_concepts fallback ON fallback.discipline_group_id = g.id AND fallback.is_active
                    AND fallback.charge_type = 'ACTIVITY' AND fallback.is_default
                WHERE e.enrolled_on <= :today AND (e.ended_on IS NULL OR e.ended_on > :today)
            ), unissued AS (
                SELECT candidate.*
                FROM candidates candidate
                WHERE candidate.concept_id IS NOT NULL AND NOT EXISTS (
                    SELECT 1 FROM charges issued
                    WHERE issued.billing_period_id = :periodId
                        AND (issued.charge_type = 'MEMBERSHIP' AND candidate.enrollment_id IS NULL
                                 AND issued.member_id = candidate.member_id
                             OR issued.charge_type = 'ACTIVITY' AND issued.enrollment_id = candidate.enrollment_id)
                )
            )
            SELECT m.*, candidate.enrollment_id, c.id AS concept_id, c.charge_type, c.name AS concept_name,
                   candidate.income_account_id AS account_id, candidate.discipline_name, candidate.group_name,
                   price.amount
            FROM active_members m
            LEFT JOIN unissued candidate ON candidate.member_id = m.id
            LEFT JOIN billable_concepts c ON c.id = candidate.concept_id
            LEFT JOIN LATERAL (
                SELECT amount FROM concept_prices
                WHERE concept_id = c.id AND valid_from <= :today
                ORDER BY valid_from DESC LIMIT 1
            ) price ON TRUE
            ORDER BY m.member_number, candidate.enrollment_id NULLS FIRST
            """;

    private final NamedParameterJdbcTemplate jdbc;

    BillingGenerationRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    List<Candidate> findCandidates(BillingPeriodResponse period, LocalDate today) {
        return jdbc.query(CANDIDATES, Map.of("periodId", period.id(), "month", period.month(), "today", today),
                (rs, row) -> {
                    var member = new BillingMember(rs.getInt("id"), rs.getInt("member_number"),
                            rs.getString("member_name"), rs.getInt("person_id"),
                            rs.getObject("birth_date", LocalDate.class), rs.getObject("guardian_person_id", Integer.class),
                            rs.getString("category_name"), rs.getBoolean("category_overridden"),
                            rs.getObject("min_age", Integer.class), rs.getObject("max_age", Integer.class));
                    Integer conceptId = rs.getObject("concept_id", Integer.class);
                    if (conceptId == null) {
                        return new Candidate(member, null);
                    }
                    var charge = new BillableCharge(conceptId, ChargeDescriptions.conceptName(
                            rs.getString("discipline_name"), rs.getString("group_name"),
                            member.category(), rs.getString("concept_name")),
                            ChargeType.valueOf(rs.getString("charge_type")), rs.getObject("enrollment_id", Long.class),
                            rs.getBigDecimal("amount"), rs.getObject("account_id", Integer.class));
                    return new Candidate(member, charge);
                });
    }

    /** Los cargos de cuota y de actividad del período que siguen en pie: los anulados no cuentan. */
    long countIssued(int periodId) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM charges
                WHERE billing_period_id = :periodId AND status <> 'CANCELLED'
                    AND charge_type IN ('MEMBERSHIP', 'ACTIVITY')
                """, Map.of("periodId", periodId), Long.class);
    }

    record BillingMember(int id, int number, String name, int personId, LocalDate birthDate, Integer guardianId,
                         String category, boolean categoryOverridden, Integer minAge, Integer maxAge) {
    }

    record BillableCharge(int conceptId, String conceptName, ChargeType type, Long enrollmentId, BigDecimal amount,
                          Integer accountId) {
    }

    record Candidate(BillingMember member, BillableCharge charge) {
    }
}
