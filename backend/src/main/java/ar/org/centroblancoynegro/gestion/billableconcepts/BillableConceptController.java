package ar.org.centroblancoynegro.gestion.billableconcepts;

import ar.org.centroblancoynegro.gestion.billableconcepts.BillableConceptQueryRepository.ConceptResponse;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiExceptionHandler;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

/**
 * Conceptos del catálogo, para elegirlos en otras pantallas (US-99 elige el
 * concepto de inscripción). Lo puede usar cualquier usuario con sesión.
 *
 * <p>Por ahora solo lista los esporádicos ({@code type=OTHER}): los de cuota
 * societaria y de actividad arman su nombre con la categoría o el grupo, y
 * eso es del Catálogo.
 */
@RestController
@RequestMapping(BillableConceptController.PATH)
public class BillableConceptController {

    public static final String PATH = "/api/billable-concepts";
    private static final String OTHER = "OTHER";

    private final BillableConceptQueryRepository concepts;
    private final Clock clock;

    public BillableConceptController(BillableConceptQueryRepository concepts, Clock clock) {
        this.concepts = concepts;
        this.clock = clock;
    }

    /** Activos e inactivos, con su precio vigente hoy en Argentina. */
    @GetMapping
    @Transactional(readOnly = true)
    public List<ConceptResponse> list(@RequestParam(required = false) String type) {
        if (!OTHER.equals(type)) {
            throw new ApiException(ApiExceptionHandler.validationError(List.of("type")));
        }
        return concepts.findOther(LocalDate.now(clock));
    }
}
