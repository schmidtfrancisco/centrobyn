package ar.org.centroblancoynegro.gestion.checks;

/**
 * Estado de un cheque. Coincide con el enum {@code check_status} de la base, con
 * los mismos nombres y en el mismo orden.
 */
public enum CheckStatus {
    /** Recibido y todavía en el club: así nace uno recibido. */
    IN_PORTFOLIO,
    DEPOSITED,
    CLEARED,
    REJECTED,
    ENDORSED,
    DELIVERED,
    CANCELLED
}
