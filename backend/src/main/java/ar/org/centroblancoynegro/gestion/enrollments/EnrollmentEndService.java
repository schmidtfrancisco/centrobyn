package ar.org.centroblancoynegro.gestion.enrollments;

import ar.org.centroblancoynegro.gestion.disciplinegroups.DisciplineGroupRepository;
import ar.org.centroblancoynegro.gestion.enrollments.EnrollmentDtos.EndBeforeEnrollment;
import ar.org.centroblancoynegro.gestion.enrollments.EnrollmentDtos.EndEnrollmentRequest;
import ar.org.centroblancoynegro.gestion.enrollments.EnrollmentDtos.EndGroupEnrollmentsRequest;
import ar.org.centroblancoynegro.gestion.enrollments.EnrollmentDtos.EndGroupEnrollmentsResponse;
import ar.org.centroblancoynegro.gestion.enrollments.EnrollmentDtos.EndedEnrollmentResponse;
import ar.org.centroblancoynegro.gestion.enrollments.EnrollmentDtos.EnrollmentAlreadyEnded;
import ar.org.centroblancoynegro.gestion.enrollments.EnrollmentDtos.GroupEnrollmentResponse;
import ar.org.centroblancoynegro.gestion.enrollments.EnrollmentRepository.Enrollment;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiExceptionHandler;
import ar.org.centroblancoynegro.gestion.web.ApiProblem;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Dar de baja una inscripción (US-30): se llena su fecha de cierre y nada más.
 * Los cargos ya emitidos, las otras inscripciones y el socio quedan como están;
 * el cupo y la generación mensual dejan de verla desde esa fecha.
 */
@Service
public class EnrollmentEndService {

    private final EnrollmentRepository enrollments;
    private final DisciplineGroupRepository groups;
    private final Clock clock;

    public EnrollmentEndService(EnrollmentRepository enrollments, DisciplineGroupRepository groups, Clock clock) {
        this.enrollments = enrollments;
        this.groups = groups;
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
        if (isEnded(enrollment, today)) {
            throw new ApiException(new ApiProblem(409, "La inscripción ya está cerrada",
                    "ENROLLMENT_ALREADY_ENDED", Map.of("endedOn", previousEnd)));
        }

        enrollments.end(id, endedOn);
        return new EndedEnrollmentResponse(id, enrolledOn, endedOn, endedOn.isAfter(today), enrollment.member(),
                enrollment.group());
    }

    @Transactional
    public EndGroupEnrollmentsResponse endGroup(Integer groupId, EndGroupEnrollmentsRequest request) {
        LocalDate endedOn = request.endedOn();
        List<Long> ids = request.enrollmentIds();
        List<String> fields = new ArrayList<>();
        if (endedOn == null) {
            fields.add("endedOn");
        }
        if (ids == null || ids.isEmpty() || ids.stream().anyMatch(Objects::isNull)
                || new HashSet<>(ids).size() != ids.size()) {
            fields.add("enrollmentIds");
        }
        if (!fields.isEmpty()) {
            throw new ApiException(ApiExceptionHandler.validationError(fields));
        }
        if (!groups.existsById(groupId)) {
            throw new ApiException(ApiProblem.of(404, "El grupo no existe", "GROUP_NOT_FOUND"));
        }

        List<Enrollment> selected = enrollments.findGroupEnrollmentsForUpdate(groupId, ids);
        if (selected.size() != ids.size()) {
            throw new ApiException(ApiExceptionHandler.validationError(List.of("enrollmentIds")));
        }

        LocalDate today = LocalDate.now(clock);
        List<EnrollmentAlreadyEnded> alreadyEnded = selected.stream()
                .filter(enrollment -> isEnded(enrollment, today))
                .map(enrollment -> new EnrollmentAlreadyEnded(enrollment.id(), enrollment.period().endedOn(),
                        enrollment.member()))
                .toList();
        if (!alreadyEnded.isEmpty()) {
            throw new ApiException(new ApiProblem(409, "Hay inscripciones que ya están cerradas",
                    "ENROLLMENT_ALREADY_ENDED", Map.of("enrollments", alreadyEnded)));
        }

        List<EndBeforeEnrollment> beforeEnrollment = selected.stream()
                .filter(enrollment -> endedOn.isBefore(enrollment.period().enrolledOn()))
                .map(enrollment -> new EndBeforeEnrollment(enrollment.id(), enrollment.period().enrolledOn(),
                        enrollment.member()))
                .toList();
        if (!beforeEnrollment.isEmpty()) {
            throw new ApiException(new ApiProblem(400, "La fecha de baja es anterior a la inscripción",
                    "END_BEFORE_ENROLLMENT", Map.of("enrollments", beforeEnrollment)));
        }

        selected.forEach(enrollment -> enrollments.end(enrollment.id(), endedOn));
        boolean active = endedOn.isAfter(today);
        List<GroupEnrollmentResponse> result = selected.stream()
                .map(enrollment -> new GroupEnrollmentResponse(enrollment.id(), enrollment.period().enrolledOn(),
                        endedOn, active, enrollment.member()))
                .toList();
        return new EndGroupEnrollmentsResponse(endedOn, result.size(), result);
    }

    private static boolean isEnded(Enrollment enrollment, LocalDate today) {
        LocalDate endedOn = enrollment.period().endedOn();
        return endedOn != null && !endedOn.isAfter(today);
    }
}
