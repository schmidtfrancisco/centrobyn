package ar.org.centroblancoynegro.gestion.membercategories;

import ar.org.centroblancoynegro.gestion.membercategories.MemberCategoryDtos.MemberCategoryRequest;
import ar.org.centroblancoynegro.gestion.membercategories.MemberCategoryDtos.MemberCategoryResponse;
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
 * Categorías de socio (US-12). Quién puede usar cada endpoint está en
 * {@code SecurityConfig}: ver, cualquier usuario con sesión (el alta de socio
 * elige la categoría); crear y editar, solo el administrador.
 */
@RestController
@RequestMapping(MemberCategoryController.PATH)
public class MemberCategoryController {

    public static final String PATH = "/api/member-categories";

    private final MemberCategoryService service;

    public MemberCategoryController(MemberCategoryService service) {
        this.service = service;
    }

    @GetMapping
    public List<MemberCategoryResponse> findAll() {
        return service.findAll();
    }

    @PostMapping
    public ResponseEntity<MemberCategoryResponse> create(@RequestBody MemberCategoryRequest request) {
        MemberCategoryResponse created = service.create(request);
        return ResponseEntity.created(URI.create(PATH + "/" + created.id())).body(created);
    }

    @PutMapping("/{id}")
    public MemberCategoryResponse update(@PathVariable Integer id, @RequestBody MemberCategoryRequest request) {
        return service.update(id, request);
    }
}
