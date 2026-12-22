package ar.org.centroblancoynegro.gestion.auth;

import ar.org.centroblancoynegro.gestion.billableconcepts.ConceptPriceController;
import ar.org.centroblancoynegro.gestion.billingperiods.BillingPeriodController;
import ar.org.centroblancoynegro.gestion.web.ApiProblem;
import ar.org.centroblancoynegro.gestion.web.ApiProblemWriter;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.access.AccessDeniedHandlerImpl;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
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

    private static final PathPatternRequestMatcher PRICE_COLLECTION =
            PathPatternRequestMatcher.withDefaults().matcher(ConceptPriceController.PATH);
    private static final PathPatternRequestMatcher PRICE_ITEM =
            PathPatternRequestMatcher.withDefaults().matcher(ConceptPriceController.PATH + "/{priceId}");
    private static final PathPatternRequestMatcher BILLING_GENERATION =
            PathPatternRequestMatcher.withDefaults().matcher(BillingPeriodController.PATH + "/{year}/{month}/generate");

    private final ApiProblemWriter problems;
    private final AccessDeniedHandler csrfHandler = new AccessDeniedHandlerImpl();

    public ForbiddenHandler(ApiProblemWriter problems) {
        this.problems = problems;
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
                       AccessDeniedException exception) throws IOException, ServletException {
        if (exception instanceof CsrfException) {
            // CSRF se evalúa antes de la autorización y puede interceptar pedidos sin sesión.
            if (SecurityContextHolder.getContext().getAuthentication() == null
                    && (PRICE_COLLECTION.matches(request) || PRICE_ITEM.matches(request)
                            || BILLING_GENERATION.matches(request))) {
                problems.write(response, LoginHandlers.UNAUTHENTICATED);
            } else {
                csrfHandler.handle(request, response, exception);
            }
        } else {
            problems.write(response, FORBIDDEN);
        }
    }
}
