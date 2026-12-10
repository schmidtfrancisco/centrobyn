package ar.org.centroblancoynegro.gestion.teachers;

/**
 * Los otros roles vigentes que puede tener en el club la persona de un
 * profesor. Al editar sus datos personales, la pantalla avisa que el cambio
 * también los alcanza.
 */
public enum OtherRole {
    /** Socio activo. */
    MEMBER,
    /** Responsable de un socio activo. */
    GUARDIAN,
    /** Tercero activo. */
    THIRD_PARTY,
    /** Cobrador activo. */
    COLLECTOR
}
