package ar.org.centroblancoynegro.gestion.users;

import java.util.EnumSet;
import java.util.Set;

/**
 * Roles de usuario. Coincide con el enum {@code user_role} de la base,
 * con los mismos nombres y en el mismo orden.
 */
public enum UserRole {
    ADMIN,
    STAFF,
    GATEKEEPER,
    TEACHER,
    MEMBER,
    ACCOUNTANT,
    COLLECTOR;

    /**
     * Los que asigna el administrador (US-96). Socio y responsable son de otra
     * historia, y el de profesor queda para más adelante.
     */
    public static final Set<UserRole> ASSIGNABLE = EnumSet.of(ADMIN, STAFF, GATEKEEPER, ACCOUNTANT, COLLECTOR);
}
