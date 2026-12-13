package ar.org.centroblancoynegro.gestion.members;

/**
 * Los otros roles vigentes que puede tener en el club la persona de un
 * responsable (US-9). Al editar sus datos, la pantalla avisa que el cambio
 * también los alcanza.
 */
public enum GuardianRole {
    /** Socio activo. */
    MEMBER,
    /** Profesor activo. */
    TEACHER,
    /** Tercero activo. */
    THIRD_PARTY,
    /** Cobrador activo. */
    COLLECTOR
}
