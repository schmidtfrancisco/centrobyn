package ar.org.centroblancoynegro.gestion.collectionfollowup;

import ar.org.centroblancoynegro.gestion.collectionfollowup.CollectionFollowUpDtos.FollowUpResponse;
import ar.org.centroblancoynegro.gestion.collectionfollowup.CollectionFollowUpDtos.VisitsResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Seguimiento de los cobradores (US-83). Solo consulta. Lo ven la secretaría y el
 * administrador ({@code SecurityConfig}). Sin {@code month} ({@code AAAA-MM}), el mes
 * en curso.
 */
@RestController
@RequestMapping(CollectionFollowUpController.PATH)
public class CollectionFollowUpController {

    public static final String PATH = "/api/collection-follow-up";

    private final CollectionFollowUpService followUp;

    public CollectionFollowUpController(CollectionFollowUpService followUp) {
        this.followUp = followUp;
    }

    @GetMapping
    public FollowUpResponse summaries(@RequestParam(required = false) String month) {
        return followUp.summaries(month);
    }

    /** Sin {@code collectorId}, las visitas de todos los cobradores; {@code results} va separado por coma. */
    @GetMapping("/visits")
    public VisitsResponse visits(@RequestParam(required = false) String month,
                                 @RequestParam(required = false) Integer collectorId,
                                 @RequestParam(required = false) String results,
                                 @RequestParam(required = false) String search) {
        return followUp.visits(month, collectorId, results, search);
    }
}
