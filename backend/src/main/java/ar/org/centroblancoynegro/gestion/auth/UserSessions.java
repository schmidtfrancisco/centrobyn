package ar.org.centroblancoynegro.gestion.auth;

import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.stereotype.Component;

import java.util.Objects;

/**
 * Las sesiones abiertas de cada usuario. Viven en la memoria del backend; el
 * {@link SessionRegistry} sabe cuáles tiene cada uno porque las registra al entrar.
 *
 * <p>Cerrar una sesión la marca como vencida: en el siguiente pedido con esa
 * cookie, la sesión se descarta y la respuesta es 401 UNAUTHENTICATED.
 */
@Component
public class UserSessions {

    private final SessionRegistry registry;

    public UserSessions(SessionRegistry registry) {
        this.registry = registry;
    }

    /** Cierra todas las sesiones del usuario: al volver a entrar, se leen de nuevo sus datos y roles. */
    public void closeAll(Integer userId) {
        for (Object principal : registry.getAllPrincipals()) {
            if (principal instanceof AuthenticatedUser user && Objects.equals(user.getId(), userId)) {
                registry.getAllSessions(principal, false).forEach(SessionInformation::expireNow);
            }
        }
    }
}
