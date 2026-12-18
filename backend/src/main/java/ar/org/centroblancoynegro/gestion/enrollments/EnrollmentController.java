package ar.org.centroblancoynegro.gestion.enrollments;

import ar.org.centroblancoynegro.gestion.enrollments.EnrollmentDtos.CreateEnrollmentRequest;
import ar.org.centroblancoynegro.gestion.enrollments.EnrollmentDtos.CreatedEnrollmentResponse;
import ar.org.centroblancoynegro.gestion.enrollments.EnrollmentDtos.EndEnrollmentRequest;
import ar.org.centroblancoynegro.gestion.enrollments.EnrollmentDtos.EndedEnrollmentResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;

/**
 * Inscribir un socio a un grupo (US-29) y darle de baja esa inscripción (US-30).
 * Solo secretaría y administrador ({@code SecurityConfig}).
 */
@RestController
@RequestMapping(EnrollmentController.PATH)
public class EnrollmentController {

    public static final String PATH = "/api/enrollments";

    private final EnrollmentCreationService service;
    private final EnrollmentEndService endService;

    public EnrollmentController(EnrollmentCreationService service, EnrollmentEndService endService) {
        this.service = service;
        this.endService = endService;
    }

    @PostMapping
    public ResponseEntity<CreatedEnrollmentResponse> create(@RequestBody CreateEnrollmentRequest request) {
        CreatedEnrollmentResponse created = service.create(request);
        return ResponseEntity.created(URI.create(PATH + "/" + created.id())).body(created);
    }

    /** Con una baja ya programada, la fecha nueva la reemplaza. */
    @PostMapping("/{id}/end")
    public EndedEnrollmentResponse end(@PathVariable Long id, @RequestBody EndEnrollmentRequest request) {
        return endService.end(id, request);
    }
}
