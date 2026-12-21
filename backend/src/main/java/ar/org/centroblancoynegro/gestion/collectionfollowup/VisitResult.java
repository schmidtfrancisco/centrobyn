package ar.org.centroblancoynegro.gestion.collectionfollowup;

/** El resultado de una visita del cobrador (tipo {@code visit_result}). {@code PENDING}: todavía no se visitó. */
public enum VisitResult {
    COLLECTED,
    NOT_HOME,
    WILL_PAY_LATER,
    ALREADY_PAID,
    REFUSED,
    MOVED,
    PENDING
}
