package ar.org.centroblancoynegro.gestion.disciplinegroups;

import ar.org.centroblancoynegro.gestion.disciplinegroups.DisciplineGroupDtos.CreateDisciplineGroupRequest;
import ar.org.centroblancoynegro.gestion.disciplinegroups.DisciplineGroupDtos.DisciplineGroupListItem;
import ar.org.centroblancoynegro.gestion.disciplinegroups.DisciplineGroupDtos.DisciplineGroupResponse;
import ar.org.centroblancoynegro.gestion.disciplinegroups.DisciplineGroupDtos.UpdateDisciplineGroupRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;

/**
 * Grupos de disciplinas (US-35, US-19 y US-22). Los ven, crean y editan la secretaría y el
 * administrador ({@code SecurityConfig}).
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

    @GetMapping("/{id}")
    public DisciplineGroupResponse get(@PathVariable Integer id) {
        return service.get(id);
    }

    @PostMapping("/{id}/deactivate")
    public DisciplineGroupResponse deactivate(@PathVariable Integer id) {
        return service.deactivate(id);
    }

    @PostMapping("/{id}/reactivate")
    public DisciplineGroupResponse reactivate(@PathVariable Integer id) {
        return service.reactivate(id);
    }

    @PostMapping
    public ResponseEntity<DisciplineGroupResponse> create(@RequestBody CreateDisciplineGroupRequest request) {
        DisciplineGroupResponse created = service.create(request);
        return ResponseEntity.created(URI.create(PATH + "/" + created.id())).body(created);
    }

    @PutMapping("/{id}")
    public DisciplineGroupResponse update(@PathVariable Integer id,
                                          @RequestBody UpdateDisciplineGroupRequest request) {
        return service.update(id, request);
    }
}
