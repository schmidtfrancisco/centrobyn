package ar.org.centroblancoynegro.gestion.disciplinegroups;

import ar.org.centroblancoynegro.gestion.disciplinegroups.DisciplineGroupDtos.DisciplineGroupListItem;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Grupos de disciplinas (US-35). Los ven la secretaría y el administrador
 * ({@code SecurityConfig}).
 */
@RestController
@RequestMapping(DisciplineGroupController.PATH)
public class DisciplineGroupController {

    public static final String PATH = "/api/discipline-groups";

    private final DisciplineGroupService service;

    public DisciplineGroupController(DisciplineGroupService service) {
        this.service = service;
    }

    /** Todos los filtros son opcionales; sin ninguno, los grupos activos de disciplinas activas. */
    @GetMapping
    public List<DisciplineGroupListItem> find(@RequestParam(required = false) String search,
                                              @RequestParam(required = false) Integer disciplineId,
                                              @RequestParam(required = false) GroupGender gender,
                                              @RequestParam(defaultValue = "false") boolean withCapacity,
                                              @RequestParam(defaultValue = "false") boolean includeInactive) {
        return service.find(new DisciplineGroupFilter(search, disciplineId, gender, withCapacity, includeInactive));
    }
}
