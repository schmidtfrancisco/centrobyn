package ar.org.centroblancoynegro.gestion.auth;

import ar.org.centroblancoynegro.gestion.web.ApiProblemWriter;
import org.springframework.security.web.session.SessionInformationExpiredEvent;
import org.springframework.security.web.session.SessionInformationExpiredStrategy;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Pedido con una sesión que se cerró desde afuera (por ejemplo, al desactivar
 * al usuario o cambiarle los roles): para el cliente es lo mismo que no tener
 * sesión, 401 UNAUTHENTICATED.
 */
@Component
public class ExpiredSessionHandler implements SessionInformationExpiredStrategy {

    private final ApiProblemWriter problems;

    public ExpiredSessionHandler(ApiProblemWriter problems) {
        this.problems = problems;
    }

    @Override
    public void onExpiredSessionDetected(SessionInformationExpiredEvent event) throws IOException {
        problems.write(event.getResponse(), LoginHandlers.UNAUTHENTICATED);
    }
}
