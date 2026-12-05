package ar.org.centroblancoynegro.gestion.users;

import java.time.Instant;

/**
 * Estado de un usuario. Se calcula, no se guarda. Si corresponden varios, gana
 * el primero de este orden: desactivado, bloqueado, sin activar, activo.
 */
public enum UserStatus {
    /** {@code is_active} falso. */
    INACTIVE,
    /** {@code locked_until} posterior a ahora. */
    LOCKED,
    /** Sin contraseña: todavía no usó el enlace de invitación. */
    PENDING,
    ACTIVE;

    public static UserStatus of(boolean active, Instant lockedUntil, boolean hasPassword, Instant now) {
        if (!active) {
            return INACTIVE;
        }
        if (lockedUntil != null && lockedUntil.isAfter(now)) {
            return LOCKED;
        }
        if (!hasPassword) {
            return PENDING;
        }
        return ACTIVE;
    }
}
