package ar.org.centroblancoynegro.gestion.familygroups;

import ar.org.centroblancoynegro.gestion.familygroups.FamilyGroupDtos.FamilyGroupResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Búsqueda de grupos familiares (US-1: elegir el grupo del socio nuevo). Solo
 * secretaría y administrador; ver {@code SecurityConfig}.
 */
@RestController
@RequestMapping(FamilyGroupController.PATH)
public class FamilyGroupController {

    public static final String PATH = "/api/family-groups";

    private final FamilyGroupQueryRepository groups;

    public FamilyGroupController(FamilyGroupQueryRepository groups) {
        this.groups = groups;
    }

    /**
     * Con {@code guardianPersonId}: los grupos de los socios de los que esa
     * persona es responsable (la sugerencia del alta). Con {@code search}: por
     * nombre del grupo o de un integrante. Siempre solo los grupos activos.
     */
    @GetMapping
    public List<FamilyGroupResponse> find(@RequestParam(required = false) String search,
                                          @RequestParam(required = false) Integer guardianPersonId) {
        if (guardianPersonId != null) {
            return groups.findByGuardian(guardianPersonId);
        }
        if (search != null && !search.isBlank()) {
            return groups.search(search);
        }
        return List.of();
    }
}
