package ar.org.centroblancoynegro.gestion.members;

import ar.org.centroblancoynegro.gestion.members.GuardianDtos.GuardianResponse;
import ar.org.centroblancoynegro.gestion.members.GuardianDtos.LinkGuardianRequest;
import ar.org.centroblancoynegro.gestion.members.GuardianDtos.UpdateGuardianRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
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
 * Responsables de un socio (US-9). Solo secretaría y administrador, como todo
 * {@code /api/members} ({@code SecurityConfig}).
 */
@RestController
@RequestMapping(GuardianController.PATH)
public class GuardianController {

    public static final String PATH = MemberController.PATH + "/{memberId}/guardians";

    private final GuardianService service;

    public GuardianController(GuardianService service) {
        this.service = service;
    }

    @GetMapping
    public List<GuardianResponse> list(@PathVariable Integer memberId) {
        return service.list(memberId);
    }

    /** Con una persona existente o con una nueva, que se crea en la misma operación. */
    @PostMapping
    public ResponseEntity<GuardianResponse> link(@PathVariable Integer memberId,
                                                 @RequestBody LinkGuardianRequest request) {
        GuardianResponse created = service.link(memberId, request);
        return ResponseEntity.created(URI.create(MemberController.PATH + "/" + memberId + "/guardians/"
                + created.id())).body(created);
    }

    @PutMapping("/{id}")
    public GuardianResponse update(@PathVariable Integer memberId, @PathVariable Integer id,
                                   @RequestBody UpdateGuardianRequest request) {
        return service.update(memberId, id, request);
    }

    /** Devuelve todos los responsables del socio, con el primario ya cambiado. */
    @PostMapping("/{id}/make-primary")
    public List<GuardianResponse> makePrimary(@PathVariable Integer memberId, @PathVariable Integer id) {
        return service.makePrimary(memberId, id);
    }

    /** {@code newPrimaryId} es obligatorio solo al desvincular al primario. */
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> unlink(@PathVariable Integer memberId, @PathVariable Integer id,
                                       @RequestParam(required = false) Integer newPrimaryId) {
        service.unlink(memberId, id, newPrimaryId);
        return ResponseEntity.noContent().build();
    }
}
