package ar.org.centroblancoynegro.gestion.teachers;

import ar.org.centroblancoynegro.gestion.people.DocumentType;
import ar.org.centroblancoynegro.gestion.people.PeopleDtos.PersonData;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.LocalDate;
import java.util.List;

/** Pedidos y respuestas de {@code /api/teachers}. */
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
     * Ficha del profesor (US-26). También la devuelven el alta, la edición, la
     * desactivación y la reactivación (US-25).
     *
     * @param hiredOn    {@code null} si no está cargada
     * @param thirdParty el tercero vinculado a la misma persona, activo o inactivo; {@code null} si no es tercero
     * @param otherRoles los otros roles vigentes de la persona, en el orden del enum; vacía si solo es profesor
     */
    public record TeacherProfileResponse(
            Integer id,
            @JsonProperty("isActive") boolean isActive,
            LocalDate hiredOn,
            String notes,
            ProfilePerson person,
            ProfileThirdParty thirdParty,
            List<OtherRole> otherRoles) {
    }

    /**
     * Alta de profesor (US-25): va {@code personId} o {@code person}, uno de los dos.
     *
     * @param personId persona ya registrada, que no se modifica
     * @param person   persona nueva, con las reglas del alta de socio
     * @param hiredOn  opcional; hoy o antes
     */
    public record CreateTeacherRequest(Integer personId, PersonData person, LocalDate hiredOn, String notes) {
    }

    /**
     * Edición de profesor (US-25).
     *
     * @param person los datos corregidos de la persona: cambian en todos sus roles
     */
    public record UpdateTeacherRequest(PersonData person, LocalDate hiredOn, String notes) {
    }

    /** Un grupo activo, de disciplina activa, que impide desactivar al profesor. */
    public record ActiveGroup(Integer id, String name, TeacherRole role, DisciplineRef discipline) {
    }

    public record DisciplineRef(Integer id, String name) {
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
