package ar.org.centroblancoynegro.gestion.disciplinegroups;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Respuestas de {@code /api/discipline-groups}. */
public final class DisciplineGroupDtos {

    private DisciplineGroupDtos() {
    }

    public record DisciplineSummary(
            Integer id,
            String name,
            String icon,
            String colorHex,
            @JsonProperty("isActive") boolean isActive) {
    }

    /** @param id el del profesor, no el de la persona */
    public record TeacherSummary(Integer id, String firstName, String lastName) {
    }

    /**
     * @param gender            {@code null} si no está definido
     * @param capacity          {@code null} si no tiene límite
     * @param activeEnrollments sin las que ya terminaron
     * @param headTeacher       {@code null} si no tiene profesor principal
     */
    public record DisciplineGroupListItem(
            Integer id,
            String name,
            DisciplineSummary discipline,
            Integer minAge,
            Integer maxAge,
            GroupGender gender,
            Integer capacity,
            long activeEnrollments,
            @JsonProperty("isActive") boolean isActive,
            TeacherSummary headTeacher) {
    }
}
