package ar.org.centroblancoynegro.gestion.members;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.Optional;

/**
 * Lo que el alta necesita del módulo de cargos: el concepto de inscripción
 * configurado en {@code club_settings}, su precio vigente, el período del mes y
 * el cargo de inscripción.
 */
@Repository
public class EnrollmentChargeRepository {

    /**
     * El concepto se identifica por el id guardado en la configuración, nunca
     * por código. Precio vigente: el de mayor {@code valid_from} que no sea
     * posterior a hoy.
     */
    private static final String CONCEPT = """
            SELECT bc.id, bc.name, bc.is_active,
                   a.id AS account_id, a.is_active AS account_active, a.is_postable AS account_postable,
                   (SELECT cp.amount FROM concept_prices cp
                    WHERE cp.concept_id = bc.id AND cp.valid_from <= ?
                    ORDER BY cp.valid_from DESC LIMIT 1) AS amount
            FROM club_settings s
            JOIN billable_concepts bc ON bc.id = s.enrollment_concept_id
            LEFT JOIN accounts a ON a.id = bc.income_account_id
            WHERE s.id = 1
            """;

    /** Se bloquea en modo compartido: la generación del mes no puede cambiarle el estado mientras dura el alta. */
    private static final String PERIOD = """
            SELECT id, status::text AS status FROM billing_periods WHERE year = ? AND month = ? FOR SHARE
            """;

    private static final String INSERT_CHARGE = """
            INSERT INTO charges (billing_period_id, member_id, billed_to_person_id, charge_type, concept_id,
                                 description, amount, income_account_id)
            VALUES (?, ?, ?, 'OTHER', ?, ?, ?, ?)
            """;

    private final JdbcTemplate jdbc;

    public EnrollmentChargeRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * El concepto de inscripción tal como está hoy.
     *
     * @return vacío si la configuración no tiene concepto de inscripción
     */
    public Optional<EnrollmentConcept> findConcept(LocalDate today) {
        return jdbc.query(CONCEPT, (rs, row) -> {
            int accountId = rs.getInt("account_id");
            boolean hasAccount = !rs.wasNull();
            return new EnrollmentConcept(
                    rs.getInt("id"),
                    rs.getString("name"),
                    rs.getBoolean("is_active"),
                    hasAccount && rs.getBoolean("account_active") && rs.getBoolean("account_postable")
                            ? accountId : null,
                    rs.getBigDecimal("amount"));
        }, Date.valueOf(today)).stream().findFirst();
    }

    public Optional<BillingPeriod> findPeriod(int year, int month) {
        return jdbc.query(PERIOD, (rs, row) -> new BillingPeriod(rs.getInt("id"), rs.getString("status")),
                year, month).stream().findFirst();
    }

    /** Pendiente y con el vencimiento del período; copia descripción, importe y cuenta. */
    public void insertCharge(int periodId, int memberId, int billedToPersonId, EnrollmentConcept concept,
                             String description) {
        jdbc.update(INSERT_CHARGE, periodId, memberId, billedToPersonId, concept.id(), description,
                concept.amount(), concept.incomeAccountId());
    }

    /**
     * @param incomeAccountId {@code null} si no tiene cuenta, o si la que tiene está inactiva o no es imputable
     * @param amount          precio vigente; {@code null} si no tiene
     */
    public record EnrollmentConcept(int id, String name, boolean active, Integer incomeAccountId,
                                    BigDecimal amount) {
    }

    /** @param status {@code OPEN} o {@code GENERATED} */
    public record BillingPeriod(int id, String status) {

        public boolean isOpen() {
            return "OPEN".equals(status);
        }
    }
}
