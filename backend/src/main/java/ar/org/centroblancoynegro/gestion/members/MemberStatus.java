package ar.org.centroblancoynegro.gestion.members;

/** Estado del socio. Coincide con el enum {@code member_status} de la base. */
public enum MemberStatus {
    /** Genera cuota, puede inscribirse y el carnet valida. */
    ACTIVE,
    /** Dado de baja: se conserva para poder reactivarlo. */
    INACTIVE
}
