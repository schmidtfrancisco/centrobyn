package ar.org.centroblancoynegro.gestion.thirdparties;

import ar.org.centroblancoynegro.gestion.thirdparties.ThirdPartyDtos.ThirdPartyPage;
import ar.org.centroblancoynegro.gestion.thirdparties.ThirdPartyDtos.ThirdPartyRequest;
import ar.org.centroblancoynegro.gestion.thirdparties.ThirdPartyDtos.ThirdPartyResponse;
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

/**
 * Terceros (US-64). Quién puede usar cada endpoint está en {@code SecurityConfig}:
 * ver, administrador, secretaría y contador; el resto, administrador y secretaría.
 */
@RestController
@RequestMapping(ThirdPartyController.PATH)
public class ThirdPartyController {

    public static final String PATH = "/api/third-parties";

    private final ThirdPartyService service;

    public ThirdPartyController(ThirdPartyService service) {
        this.service = service;
    }

    @GetMapping
    public ThirdPartyPage find(@RequestParam(required = false) String search,
                               @RequestParam(defaultValue = "0") int page,
                               @RequestParam(defaultValue = "" + ThirdPartyService.DEFAULT_PAGE_SIZE) int size,
                               @RequestParam(defaultValue = "false") boolean activeOnly) {
        return service.find(search, page, size, activeOnly);
    }

    @GetMapping("/{id}")
    public ThirdPartyResponse findById(@PathVariable Integer id) {
        return service.findById(id);
    }

    @PostMapping
    public ResponseEntity<ThirdPartyResponse> create(@RequestBody ThirdPartyRequest request) {
        ThirdPartyResponse created = service.create(request);
        return ResponseEntity.created(URI.create(PATH + "/" + created.id())).body(created);
    }

    @PutMapping("/{id}")
    public ThirdPartyResponse update(@PathVariable Integer id, @RequestBody ThirdPartyRequest request) {
        return service.update(id, request);
    }

    @PostMapping("/{id}/deactivate")
    public ResponseEntity<Void> deactivate(@PathVariable Integer id) {
        service.deactivate(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/reactivate")
    public ResponseEntity<Void> reactivate(@PathVariable Integer id) {
        service.reactivate(id);
        return ResponseEntity.noContent().build();
    }
}
