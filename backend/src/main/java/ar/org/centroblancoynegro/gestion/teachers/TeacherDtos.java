package ar.org.centroblancoynegro.gestion.teachers;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/** Respuestas de {@code /api/teachers}. */
public final class TeacherDtos {

    private TeacherDtos() {
    }

    public record DisciplineSummary(Integer id, String name, String icon, String colorHex) {
    }

    public record TeacherGroup(Integer id, String name, TeacherRole role, DisciplineSummary discipline) {
    }

    /**
     * @param id     el del profesor, no el de la persona
     * @param phone  {@code null} si no está cargado
     * @param groups solo los vigentes: el grupo y su disciplina están activos
     */
    public record TeacherListItem(
            Integer id,
            String firstName,
            String lastName,
            String phone,
            @JsonProperty("isActive") boolean isActive,
            List<TeacherGroup> groups) {
    }
}
