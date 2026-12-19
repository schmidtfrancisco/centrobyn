package ar.org.centroblancoynegro.gestion.billingperiods;

import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Los períodos de facturación (US-48 y US-45). Secretaría, administrador y contador ({@code SecurityConfig}). */
@RestController
@RequestMapping(BillingPeriodController.PATH)
public class BillingPeriodController {

    public static final String PATH = "/api/billing-periods";

    private final BillingPeriodRepository periods;

    public BillingPeriodController(BillingPeriodRepository periods) {
        this.periods = periods;
    }

    /** Los del año, de enero a diciembre. Vacío: el año todavía no está abierto. */
    @GetMapping
    public List<BillingPeriodResponse> list(@RequestParam(required = false) Integer year) {
        if (year == null) {
            throw new ApiException(ApiExceptionHandler.validationError(List.of("year")));
        }
        return periods.findByYear(year);
    }
}
