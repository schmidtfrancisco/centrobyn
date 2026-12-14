package ar.org.centroblancoynegro.gestion.charges;

/** Estado de un cargo ({@code charge_status} en la base). */
public enum ChargeStatus {
    /** Deuda viva: todavía no se pagó ni se anuló. */
    PENDING,
    /** Cubierto por un pago ({@code charges.payment_id}). */
    PAID,
    /** Anulado, con fecha y motivo. */
    CANCELLED
}
