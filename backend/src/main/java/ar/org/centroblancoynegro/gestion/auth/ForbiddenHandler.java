package ar.org.centroblancoynegro.gestion.auth;

import ar.org.centroblancoynegro.gestion.web.ApiProblem;
import ar.org.centroblancoynegro.gestion.web.ApiProblemWriter;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.access.AccessDeniedHandlerImpl;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Usuario con sesión pero sin el rol que pide el endpoint: 403 FORBIDDEN.
 *
 * <p>Un token CSRF ausente o vencido sigue respondiendo un 403 sin cuerpo,
 * que es lo que el frontend reconoce para pedir un token nuevo.
 */
@Component
public class ForbiddenHandler implements AccessDeniedHandler {

    static final ApiProblem FORBIDDEN =
            ApiProblem.of(403, "No tenés permiso para hacer esta operación", "FORBIDDEN");

    private final ApiProblemWriter problems;
    private final AccessDeniedHandler csrfHandler = new AccessDeniedHandlerImpl();

    public ForbiddenHandler(ApiProblemWriter problems) {
        this.problems = problems;
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
                       AccessDeniedException exception) throws IOException, ServletException {
        if (exception instanceof CsrfException) {
            csrfHandler.handle(request, response, exception);
        } else {
            problems.write(response, FORBIDDEN);
        }
    }
}
