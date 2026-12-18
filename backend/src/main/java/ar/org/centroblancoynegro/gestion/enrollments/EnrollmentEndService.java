package ar.org.centroblancoynegro.gestion.enrollments;

import ar.org.centroblancoynegro.gestion.enrollments.EnrollmentDtos.EndEnrollmentRequest;
import ar.org.centroblancoynegro.gestion.enrollments.EnrollmentDtos.EndedEnrollmentResponse;
import ar.org.centroblancoynegro.gestion.enrollments.EnrollmentRepository.Enrollment;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiExceptionHandler;
import ar.org.centroblancoynegro.gestion.web.ApiProblem;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Dar de baja una inscripción (US-30): se llena su fecha de cierre y nada más.
 * Los cargos ya emitidos, las otras inscripciones y el socio quedan como están;
 * el cupo y la generación mensual dejan de verla desde esa fecha.
 */
@Service
public class EnrollmentEndService {

    private final EnrollmentRepository enrollments;
    private final Clock clock;

    public EnrollmentEndService(EnrollmentRepository enrollments, Clock clock) {
        this.enrollments = enrollments;
        this.clock = clock;
    }

    /**
     * Se responde el primer error en este orden: datos, fecha anterior a la
     * inscripción, existencia y ya cerrada. Una baja programada que todavía no
     * llegó se puede cambiar.
     */
    @Transactional
    public EndedEnrollmentResponse end(Long id, EndEnrollmentRequest request) {
        LocalDate endedOn = request.endedOn();
        if (endedOn == null) {
            throw new ApiException(ApiExceptionHandler.validationError(List.of("endedOn")));
        }
        Enrollment enrollment = enrollments.findByIdForUpdate(id)
                .orElseThrow(() -> new ApiException(ApiProblem.of(404, "La inscripción no existe",
                        "ENROLLMENT_NOT_FOUND")));
        LocalDate enrolledOn = enrollment.period().enrolledOn();
        if (endedOn.isBefore(enrolledOn)) {
            throw new ApiException(new ApiProblem(400, "La fecha de baja es anterior a la inscripción",
                    "END_BEFORE_ENROLLMENT", Map.of("enrolledOn", enrolledOn)));
        }
        LocalDate today = LocalDate.now(clock);
        LocalDate previousEnd = enrollment.period().endedOn();
        if (previousEnd != null && !previousEnd.isAfter(today)) {
            throw new ApiException(new ApiProblem(409, "La inscripción ya está cerrada",
                    "ENROLLMENT_ALREADY_ENDED", Map.of("endedOn", previousEnd)));
        }

        enrollments.end(id, endedOn);
        return new EndedEnrollmentResponse(id, enrolledOn, endedOn, endedOn.isAfter(today), enrollment.member(),
                enrollment.group());
    }
}
