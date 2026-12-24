package ar.org.centroblancoynegro.gestion.enrollments;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Respuestas de {@code /api/members/{memberId}/enrollments} y de
 * {@code /api/discipline-groups/{groupId}/enrollments}; pedido y respuesta de
 * {@code /api/enrollments}.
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

    /** @param conceptId la tarifa fija; {@code null}: se le cobra la que le corresponda por su categoría */
    public record CreateEnrollmentRequest(
            Integer memberId,
            Integer disciplineGroupId,
            LocalDate enrolledOn,
            Integer conceptId) {
    }

    public record DisciplineReference(Integer id, String name) {
    }

    public record GroupReference(Integer id, String name, DisciplineReference discipline) {
    }

    /** @param name el agregado del concepto; {@code null} en el general del grupo */
    public record ConceptReference(Integer id, String name) {
    }

    /** Algo que la secretaría tiene que saber, pero que no impidió inscribir. */
    public record EnrollmentWarning(WarningCode code, Map<String, Object> details) {
    }

    public enum WarningCode {

        /** El grupo quedó excedido: {@code capacity} y {@code activeEnrollments}, con la nueva incluida. */
        CAPACITY_EXCEEDED,

        /** {@code age}, a la fecha de inscripción, y el rango del grupo: {@code minAge} y {@code maxAge}. */
        AGE_OUT_OF_RANGE,

        /**
         * No se le va a poder facturar. {@code concept} es el que no tiene precio
         * vigente; {@code null} si el grupo no tiene ninguna tarifa para el socio.
         */
        NO_CURRENT_PRICE
    }

    /**
     * La inscripción recién creada (US-29).
     *
     * @param concept {@code null} si quedó sin tarifa fija
     */
    public record CreatedEnrollmentResponse(
            Long id,
            LocalDate enrolledOn,
            LocalDate endedOn,
            @JsonProperty("isActive") boolean isActive,
            MemberSummary member,
            GroupReference group,
            ConceptReference concept,
            List<EnrollmentWarning> warnings) {
    }

    /** @param endedOn el primer día en que ya no está inscripto; puede ser futuro */
    public record EndEnrollmentRequest(LocalDate endedOn) {
    }

    public record EndGroupEnrollmentsRequest(LocalDate endedOn, List<Long> enrollmentIds) {
    }

    public record EndGroupEnrollmentsResponse(LocalDate endedOn, int count,
                                               List<GroupEnrollmentResponse> enrollments) {
    }

    public record EnrollmentAlreadyEnded(Long id, LocalDate endedOn, MemberSummary member) {
    }

    public record EndBeforeEnrollment(Long id, LocalDate enrolledOn, MemberSummary member) {
    }

    /**
     * La inscripción con su fecha de baja (US-30).
     *
     * @param isActive {@code true} si la baja quedó programada para después de hoy
     */
    public record EndedEnrollmentResponse(
            Long id,
            LocalDate enrolledOn,
            LocalDate endedOn,
            @JsonProperty("isActive") boolean isActive,
            MemberSummary member,
            GroupReference group) {
    }
}
