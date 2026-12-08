package ar.org.centroblancoynegro.gestion.members;

import ar.org.centroblancoynegro.gestion.members.MemberDtos.EnrollmentFeeResponse;
import ar.org.centroblancoynegro.gestion.members.MemberDtos.MemberProfileResponse;
import ar.org.centroblancoynegro.gestion.members.MemberDtos.MemberRequest;
import ar.org.centroblancoynegro.gestion.members.MemberDtos.MemberResponse;
import ar.org.centroblancoynegro.gestion.members.MemberDtos.NextNumberResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;

/**
 * Socios (US-1: alta; US-3: ficha). Solo secretaría y administrador; ver {@code SecurityConfig}.
 */
@RestController
@RequestMapping(MemberController.PATH)
public class MemberController {

    public static final String PATH = "/api/members";

    private final MemberRegistrationService service;
    private final MemberProfileService profiles;

    public MemberController(MemberRegistrationService service, MemberProfileService profiles) {
        this.service = service;
        this.profiles = profiles;
    }

    /** La ficha del socio, activo o dado de baja. */
    @GetMapping("/{id}")
    public MemberProfileResponse profile(@PathVariable Integer id) {
        return profiles.profile(id);
    }

    /** El número que el alta propone: el siguiente al más alto registrado. */
    @GetMapping("/next-number")
    public NextNumberResponse nextNumber() {
        return service.nextNumber();
    }

    /** Lo que cobra hoy la inscripción. */
    @GetMapping("/enrollment-fee")
    public EnrollmentFeeResponse enrollmentFee() {
        return service.enrollmentFee();
    }

    @PostMapping
    public ResponseEntity<MemberResponse> register(@RequestBody MemberRequest request) {
        MemberResponse created = service.register(request);
        return ResponseEntity.created(URI.create(PATH + "/" + created.id())).body(created);
    }
}
