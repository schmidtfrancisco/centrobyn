package ar.org.centroblancoynegro.gestion.teachers;

import ar.org.centroblancoynegro.gestion.teachers.TeacherDtos.CreateTeacherRequest;
import ar.org.centroblancoynegro.gestion.teachers.TeacherDtos.TeacherListItem;
import ar.org.centroblancoynegro.gestion.teachers.TeacherDtos.TeacherProfileResponse;
import ar.org.centroblancoynegro.gestion.teachers.TeacherDtos.UpdateTeacherRequest;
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
 * Profesores (US-28: listado; US-26: ficha; US-25: administración). Solo la
 * secretaría y el administrador ({@code SecurityConfig}).
 */
@RestController
@RequestMapping(TeacherController.PATH)
public class TeacherController {

    public static final String PATH = "/api/teachers";

    private final TeacherService service;
    private final TeacherManagementService management;

    public TeacherController(TeacherService service, TeacherManagementService management) {
        this.service = service;
        this.management = management;
    }

    /** Todos los filtros son opcionales; sin ninguno, los profesores activos. */
    @GetMapping
    public List<TeacherListItem> find(@RequestParam(required = false) String search,
                                      @RequestParam(required = false) Integer disciplineId,
                                      @RequestParam(defaultValue = "false") boolean includeInactive) {
        return service.find(search, disciplineId, includeInactive);
    }

    /** La ficha del profesor, activo o inactivo. */
    @GetMapping("/{id}")
    public TeacherProfileResponse profile(@PathVariable Integer id) {
        return service.profile(id);
    }

    /** Con una persona existente o con una nueva, que se crea en la misma operación. */
    @PostMapping
    public ResponseEntity<TeacherProfileResponse> create(@RequestBody CreateTeacherRequest request) {
        TeacherProfileResponse created = management.create(request);
        return ResponseEntity.created(URI.create(PATH + "/" + created.id())).body(created);
    }

    @PutMapping("/{id}")
    public TeacherProfileResponse update(@PathVariable Integer id, @RequestBody UpdateTeacherRequest request) {
        return management.update(id, request);
    }

    @PostMapping("/{id}/deactivate")
    public TeacherProfileResponse deactivate(@PathVariable Integer id) {
        return management.deactivate(id);
    }

    @PostMapping("/{id}/reactivate")
    public TeacherProfileResponse reactivate(@PathVariable Integer id) {
        return management.reactivate(id);
    }
}
