package ar.org.centroblancoynegro.gestion.disciplines;

import ar.org.centroblancoynegro.gestion.disciplines.DisciplineDtos.DisciplineRequest;
import ar.org.centroblancoynegro.gestion.disciplines.DisciplineDtos.DisciplineResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;

/**
 * Disciplinas (US-17). Quién puede usar cada endpoint está en
 * {@code SecurityConfig}: ver, cualquier usuario con sesión; crear y editar,
 * solo el administrador.
 */
@RestController
@RequestMapping(DisciplineController.PATH)
public class DisciplineController {

    public static final String PATH = "/api/disciplines";

    private final DisciplineService service;

    public DisciplineController(DisciplineService service) {
        this.service = service;
    }

    @GetMapping
    public List<DisciplineResponse> findAll() {
        return service.findAll();
    }

    @PostMapping
    public ResponseEntity<DisciplineResponse> create(@RequestBody DisciplineRequest request) {
        DisciplineResponse created = service.create(request);
        return ResponseEntity.created(URI.create(PATH + "/" + created.id())).body(created);
    }

    @PutMapping("/{id}")
    public DisciplineResponse update(@PathVariable Integer id, @RequestBody DisciplineRequest request) {
        return service.update(id, request);
    }
}
