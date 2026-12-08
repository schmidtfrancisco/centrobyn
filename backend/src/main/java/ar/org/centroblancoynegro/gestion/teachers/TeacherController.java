package ar.org.centroblancoynegro.gestion.teachers;

import ar.org.centroblancoynegro.gestion.teachers.TeacherDtos.TeacherListItem;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Profesores (US-28). Los ven la secretaría y el administrador ({@code SecurityConfig}). */
@RestController
@RequestMapping(TeacherController.PATH)
public class TeacherController {

    public static final String PATH = "/api/teachers";

    private final TeacherService service;

    public TeacherController(TeacherService service) {
        this.service = service;
    }

    /** Todos los filtros son opcionales; sin ninguno, los profesores activos. */
    @GetMapping
    public List<TeacherListItem> find(@RequestParam(required = false) String search,
                                      @RequestParam(required = false) Integer disciplineId,
                                      @RequestParam(defaultValue = "false") boolean includeInactive) {
        return service.find(search, disciplineId, includeInactive);
    }
}
