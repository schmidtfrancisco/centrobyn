package ar.org.centroblancoynegro.gestion.clubsettings;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.Optional;

/**
 * La fila única de {@code club_settings} (la crea una migración con id 1) y lo
 * que la pantalla de configuración necesita leer de otras tablas.
 */
@Repository
public class ClubSettingsRepository {

    private static final String SELECT = """
            SELECT club_name, grace_period_days, payment_due_day, morosity_prolonged,
                   special_price_default_category, enrollment_concept_id,
                   last_desk_receipt_number, last_collector_receipt_number, last_income_receipt_number
            FROM club_settings
            WHERE id = 1
            """;

    private static final String UPDATE = """
            UPDATE club_settings
            SET club_name = ?, grace_period_days = ?, payment_due_day = ?, morosity_prolonged = ?,
                special_price_default_category = ?, enrollment_concept_id = ?,
                last_desk_receipt_number = ?, last_collector_receipt_number = ?, last_income_receipt_number = ?
            WHERE id = 1
            """;

    private static final String NEXT_DESK_RECEIPT = """
            UPDATE club_settings
            SET last_desk_receipt_number = last_desk_receipt_number + 1
            WHERE id = 1
            RETURNING last_desk_receipt_number
            """;

    private static final String CATEGORY = "SELECT id, name, is_active FROM member_categories WHERE id = ?";

    /**
     * Cuenta usable: activa e imputable, lo mismo que exige el alta de socio para
     * generar el cargo. Precio vigente: el de mayor {@code valid_from} que no sea posterior a hoy.
     */
    private static final String CONCEPT = """
            SELECT bc.id, bc.name, bc.charge_type::text AS charge_type, bc.is_active,
                   (a.id IS NOT NULL AND a.is_active AND a.is_postable) AS has_account,
                   (SELECT cp.amount FROM concept_prices cp
                    WHERE cp.concept_id = bc.id AND cp.valid_from <= ?
                    ORDER BY cp.valid_from DESC LIMIT 1) AS amount
            FROM billable_concepts bc
            LEFT JOIN accounts a ON a.id = bc.income_account_id
            WHERE bc.id = ?
            """;

    /** Activos o no: un grupo inactivo también tiene su tarifa de socio pleno atada a la categoría. */
    private static final String HAS_GROUPS = "SELECT EXISTS (SELECT 1 FROM discipline_groups)";

    /**
     * Talonarios que ya emitieron algún recibo, anulado o no. Cobradores: pagos
     * de la cobranza a domicilio; secretaría: los demás pagos; ingresos varios:
     * ingresos con número de recibo.
     */
    private static final String ISSUED = """
            SELECT EXISTS (SELECT 1 FROM payments p
                           WHERE NOT EXISTS (SELECT 1 FROM collection_assignments ca
                                             WHERE ca.payment_id = p.id)) AS desk,
                   EXISTS (SELECT 1 FROM collection_assignments ca
                           JOIN payments p ON p.id = ca.payment_id) AS collector,
                   EXISTS (SELECT 1 FROM cash_transactions ct
                           WHERE ct.receipt_number IS NOT NULL) AS income
            """;

    private static final RowMapper<Settings> SETTINGS = (rs, row) -> new Settings(
            rs.getString("club_name"),
            rs.getInt("grace_period_days"),
            rs.getInt("payment_due_day"),
            rs.getInt("morosity_prolonged"),
            rs.getObject("special_price_default_category", Integer.class),
            rs.getObject("enrollment_concept_id", Integer.class),
            rs.getLong("last_desk_receipt_number"),
            rs.getLong("last_collector_receipt_number"),
            rs.getLong("last_income_receipt_number"));

    private final JdbcTemplate jdbc;

    public ClubSettingsRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Settings find() {
        return jdbc.queryForObject(SELECT, SETTINGS);
    }

    /**
     * La fila bloqueada hasta el final de la transacción. La emisión de recibos
     * bloquea la misma fila para tomar el número, así que, mientras dura, nadie
     * emite el primer recibo de un talonario.
     */
    public Settings findForUpdate() {
        return jdbc.queryForObject(SELECT + " FOR UPDATE", SETTINGS);
    }

    /**
     * La fila tal como va a seguir hasta el final de la transacción: mientras
     * dura, nadie puede cambiar la configuración. Varias transacciones pueden
     * leerla así a la vez.
     */
    public Settings findForShare() {
        return jdbc.queryForObject(SELECT + " FOR SHARE", SETTINGS);
    }

    public void update(Settings settings) {
        jdbc.update(UPDATE, settings.clubName(), settings.gracePeriodDays(), settings.paymentDueDay(),
                settings.morosityProlongedDays(), settings.fullMemberCategoryId(), settings.enrollmentConceptId(),
                settings.lastDeskReceipt(), settings.lastCollectorReceipt(), settings.lastIncomeReceipt());
    }

    /**
     * Toma el número siguiente del talonario de secretaría. La fila queda
     * bloqueada hasta el final de la transacción: otro cobro espera y toma el
     * que sigue; si este falla, el contador vuelve atrás.
     */
    public long nextDeskReceipt() {
        Long number = jdbc.queryForObject(NEXT_DESK_RECEIPT, Long.class);
        if (number == null) {
            throw new IllegalStateException("No hay configuración del club");
        }
        return number;
    }

    public Optional<Category> findCategory(int id) {
        return jdbc.query(CATEGORY,
                (rs, row) -> new Category(rs.getInt("id"), rs.getString("name"), rs.getBoolean("is_active")),
                id).stream().findFirst();
    }

    public Optional<Concept> findConcept(int id, LocalDate today) {
        return jdbc.query(CONCEPT, (rs, row) -> new Concept(
                rs.getInt("id"),
                rs.getString("name"),
                rs.getString("charge_type"),
                rs.getBoolean("is_active"),
                rs.getBoolean("has_account"),
                rs.getBigDecimal("amount")), Date.valueOf(today), id).stream().findFirst();
    }

    public boolean hasGroups() {
        return Boolean.TRUE.equals(jdbc.queryForObject(HAS_GROUPS, Boolean.class));
    }

    public IssuedBooks issuedBooks() {
        return jdbc.queryForObject(ISSUED, (rs, row) -> new IssuedBooks(
                rs.getBoolean("desk"), rs.getBoolean("collector"), rs.getBoolean("income")));
    }

    /** La fila de {@code club_settings}; los talonarios guardan el <em>último</em> número emitido. */
    public record Settings(String clubName, int gracePeriodDays, int paymentDueDay, int morosityProlongedDays,
                           Integer fullMemberCategoryId, Integer enrollmentConceptId,
                           long lastDeskReceipt, long lastCollectorReceipt, long lastIncomeReceipt) {
    }

    public record Category(int id, String name, boolean active) {
    }

    /**
     * @param chargeType {@code MEMBERSHIP}, {@code ACTIVITY} u {@code OTHER}
     * @param hasAccount tiene cuenta de ingreso activa e imputable
     * @param amount     precio vigente; {@code null} si no tiene
     */
    public record Concept(int id, String name, String chargeType, boolean active, boolean hasAccount,
                          BigDecimal amount) {
    }

    /** Qué talonarios ya emitieron al menos un recibo. */
    public record IssuedBooks(boolean desk, boolean collector, boolean income) {
    }
}
