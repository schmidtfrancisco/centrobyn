package ar.org.centroblancoynegro.gestion.charges;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;

/** Lo que la anulación (US-46) lee y escribe de un cargo. */
@Repository
public class ChargeCancelRepository {

    private static final String LOCK = "SELECT id FROM charges WHERE id = :id FOR UPDATE";

    private static final String CHARGE = """
            SELECT c.status::text AS status, %s AS in_debit
            FROM charges c
            WHERE c.id = :id
            """.formatted(DebitLock.CONDITION);

    private static final String CANCEL = """
            UPDATE charges SET status = 'CANCELLED', cancelled_on = :on, cancelled_reason = :reason
            WHERE id = :id AND status = 'PENDING'
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public ChargeCancelRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * El cargo, bloqueado hasta el final de la transacción. Se lee después de
     * bloquearlo: si un cobro lo tenía, se ve cómo quedó.
     */
    public Optional<LockedCharge> lock(long id) {
        Map<String, Object> params = Map.of("id", id);
        jdbc.queryForList(LOCK, params, Long.class);
        return jdbc.query(CHARGE, params, (rs, row) -> new LockedCharge(
                ChargeStatus.valueOf(rs.getString("status")), rs.getBoolean("in_debit"))).stream().findFirst();
    }

    /** Solo cambia el estado, la fecha y el motivo: el cargo no se borra. */
    public void cancel(long id, LocalDate on, String reason) {
        int updated = jdbc.update(CANCEL, Map.of("id", id, "on", on, "reason", reason));
        if (updated != 1) {
            throw new IllegalStateException("No se pudo anular el cargo " + id);
        }
    }

    public record LockedCharge(ChargeStatus status, boolean inDebit) {
    }
}
