package ar.org.centroblancoynegro.gestion.accountingperiods;

import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiProblem;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Map;

/**
 * El control de mes contable cerrado. Es el único lugar donde se hace: lo llama
 * toda escritura o anulación de plata (pagos, movimientos manuales y
 * transferencias) con la fecha del movimiento, dentro de su transacción.
 */
@Component
public class AccountingPeriods {

    private static final int LOCK_NAMESPACE = 65;

    /** Bloqueada para lectura: el mes no cambia de estado hasta que termine la escritura. */
    private static final String IS_CLOSED = """
            SELECT is_closed FROM accounting_periods WHERE year = ? AND month = ? FOR SHARE
            """;

    private final JdbcTemplate jdbc;

    public AccountingPeriods(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Falla con {@code ACCOUNTING_PERIOD_CLOSED} si el mes está cerrado. Un mes sin registro está abierto. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void requireOpen(LocalDate date) {
        // También reserva el mes si todavía no tiene fila. El cierre debe tomar
        // pg_advisory_xact_lock con el mismo par de claves antes de insertar o actualizar.
        jdbc.queryForList("SELECT pg_advisory_xact_lock_shared(?, ?)",
                LOCK_NAMESPACE, date.getYear() * 12 + date.getMonthValue());
        boolean closed = jdbc.queryForList(IS_CLOSED, Boolean.class, date.getYear(), date.getMonthValue())
                .contains(true);
        if (closed) {
            throw new ApiException(new ApiProblem(409, "El mes contable está cerrado", "ACCOUNTING_PERIOD_CLOSED",
                    Map.of("year", date.getYear(), "month", date.getMonthValue())));
        }
    }
}
