package ar.org.centroblancoynegro.gestion.billingperiods;

import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiExceptionHandler;
import ar.org.centroblancoynegro.gestion.web.ApiProblem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Consulta de períodos de facturación, previa y generación mensual de cargos. */
@RestController
@RequestMapping(BillingPeriodController.PATH)
public class BillingPeriodController {

    public static final String PATH = "/api/billing-periods";
    private static final Logger LOG = LoggerFactory.getLogger(BillingPeriodController.class);

    private final BillingPeriodRepository periods;
    private final BillingGenerationService generation;

    public BillingPeriodController(BillingPeriodRepository periods, BillingGenerationService generation) {
        this.periods = periods;
        this.generation = generation;
    }

    /** Los del año, de enero a diciembre. Vacío: el año todavía no está abierto. */
    @GetMapping
    public List<BillingPeriodResponse> list(@RequestParam(required = false) Integer year) {
        if (year == null) {
            throw new ApiException(ApiExceptionHandler.validationError(List.of("year")));
        }
        return periods.findByYear(year);
    }

    /** Lo que se emitiría hoy y lo que falta para poder generar (US-43). No escribe nada. */
    @GetMapping("/{year}/{month}/preview")
    public BillingGenerationDtos.Preview preview(@PathVariable int year, @PathVariable int month) {
        return generation.preview(year, month);
    }

    @PostMapping("/{year}/{month}/generate")
    public BillingGenerationDtos.Result generate(@PathVariable int year, @PathVariable int month) {
        try {
            return generation.generate(year, month);
        } catch (ApiException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            LOG.error("Falló la generación de cargos del período {}/{}", year, month, exception);
            throw new ApiException(ApiProblem.of(500, "No se pudo terminar la generación", "INTERNAL_ERROR"));
        }
    }
}
