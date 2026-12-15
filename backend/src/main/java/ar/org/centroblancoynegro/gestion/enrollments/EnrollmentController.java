package ar.org.centroblancoynegro.gestion.enrollments;

import ar.org.centroblancoynegro.gestion.enrollments.EnrollmentDtos.CreateEnrollmentRequest;
import ar.org.centroblancoynegro.gestion.enrollments.EnrollmentDtos.CreatedEnrollmentResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;

/** Inscribir un socio a un grupo (US-29). Solo secretaría y administrador ({@code SecurityConfig}). */
@RestController
@RequestMapping(EnrollmentController.PATH)
public class EnrollmentController {

    public static final String PATH = "/api/enrollments";

    private final EnrollmentCreationService service;

    public EnrollmentController(EnrollmentCreationService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<CreatedEnrollmentResponse> create(@RequestBody CreateEnrollmentRequest request) {
        CreatedEnrollmentResponse created = service.create(request);
        return ResponseEntity.created(URI.create(PATH + "/" + created.id())).body(created);
    }
}
