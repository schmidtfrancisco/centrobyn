package ar.org.centroblancoynegro.gestion.teachers;

import ar.org.centroblancoynegro.gestion.people.DocumentType;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.LocalDate;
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

    /**
     * Ficha del profesor (US-26).
     *
     * @param hiredOn    {@code null} si no está cargada
     * @param thirdParty el tercero vinculado a la misma persona, activo o inactivo; {@code null} si no es tercero
     */
    public record TeacherProfileResponse(
            Integer id,
            @JsonProperty("isActive") boolean isActive,
            LocalDate hiredOn,
            String notes,
            ProfilePerson person,
            ProfileThirdParty thirdParty) {
    }

    public record ProfilePerson(
            Integer id,
            String firstName,
            String lastName,
            DocumentType documentType,
            String documentNumber,
            LocalDate birthDate,
            String email,
            String phone,
            String address) {
    }

    public record ProfileThirdParty(Integer id, String legalName, @JsonProperty("isActive") boolean isActive) {
    }
}
