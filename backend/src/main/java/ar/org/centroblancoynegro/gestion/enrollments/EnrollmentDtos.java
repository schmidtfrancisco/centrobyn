package ar.org.centroblancoynegro.gestion.enrollments;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.LocalDate;

/**
 * Respuestas de {@code /api/members/{memberId}/enrollments} y de
 * {@code /api/discipline-groups/{groupId}/enrollments}.
 */
public final class EnrollmentDtos {

    private EnrollmentDtos() {
    }

    public record DisciplineSummary(Integer id, String name, String icon, String colorHex) {
    }

    public record GroupSummary(Integer id, String name, DisciplineSummary discipline) {
    }

    /**
     * Una inscripción del socio (US-31).
     *
     * @param id       el de la inscripción
     * @param endedOn  {@code null} si no tiene fecha de baja
     * @param isActive sin fecha de baja, o con una posterior a hoy
     */
    public record MemberEnrollmentResponse(
            Long id,
            LocalDate enrolledOn,
            LocalDate endedOn,
            @JsonProperty("isActive") boolean isActive,
            GroupSummary group) {
    }

    public record MemberSummary(Integer id, Integer memberNumber, String firstName, String lastName) {
    }

    /**
     * Una inscripción al grupo (US-32).
     *
     * @param id       el de la inscripción
     * @param endedOn  {@code null} si no tiene fecha de baja
     * @param isActive sin fecha de baja, o con una posterior a hoy
     */
    public record GroupEnrollmentResponse(
            Long id,
            LocalDate enrolledOn,
            LocalDate endedOn,
            @JsonProperty("isActive") boolean isActive,
            MemberSummary member) {
    }
}
