package ar.org.centroblancoynegro.gestion.charges;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Respuestas de {@code /api/members/{memberId}/charges} (US-47). */
public final class ChargeDtos {

    private ChargeDtos() {
    }

    /** El mes facturado del cargo. */
    public record Period(int year, int month) {
    }

    /**
     * A quién se le reclaman los cargos de un socio menor: su responsable
     * primario actual.
     *
     * @param id           el de la persona del responsable
     * @param relationship {@code null} si no se cargó el vínculo
     */
    public record BilledTo(Integer id, String firstName, String lastName, String relationship) {
    }

    /**
     * Un cargo pendiente.
     *
     * @param dueDate el vencimiento efectivo: el propio del cargo si lo tiene,
     *                si no el del período
     */
    public record PendingCharge(Long id, Period period, String description, BigDecimal amount,
                                LocalDate dueDate) {
    }

    /**
     * Todos los cargos pendientes del socio, del período más viejo al más reciente.
     *
     * @param totalDue la suma de los pendientes
     * @param billedTo el responsable primario si el socio es menor; si no, {@code null}
     */
    public record PendingChargesResponse(List<PendingCharge> items, BigDecimal totalDue, BilledTo billedTo) {
    }

    /**
     * Un cargo pagado o anulado.
     *
     * @param paidOn          y {@code paymentId}, solo en los pagados
     * @param cancelledOn     y {@code cancelledReason}, solo en los anulados
     */
    public record HistoryCharge(Long id, Period period, String description, BigDecimal amount,
                                ChargeStatus status, LocalDate paidOn, Long paymentId,
                                LocalDate cancelledOn, String cancelledReason) {
    }

    /** Una página del histórico. {@code page} empieza en 0. */
    public record ChargeHistoryPage(List<HistoryCharge> items, int page, int size, long total) {
    }
}
