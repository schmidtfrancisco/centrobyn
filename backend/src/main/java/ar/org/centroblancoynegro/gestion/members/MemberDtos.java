package ar.org.centroblancoynegro.gestion.members;

import ar.org.centroblancoynegro.gestion.people.DocumentType;
import ar.org.centroblancoynegro.gestion.people.PeopleDtos.PersonData;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Cuerpos de pedido y respuesta de {@code /api/members}. */
public final class MemberDtos {

    private MemberDtos() {
    }

    /**
     * Alta de socio.
     *
     * @param personId    persona ya registrada; {@code null} para crear una con {@code person}
     * @param person      con {@code personId}, solo completa los datos que la persona no tiene.
     *                    En el responsable no se usa la dirección.
     * @param guardian    responsable principal; obligatorio si el socio es menor
     * @param familyGroup {@code id} elige un grupo existente; {@code name} crea uno nuevo
     */
    public record MemberRequest(
            Integer personId,
            PersonData person,
            Integer categoryId,
            LocalDate joinedOn,
            Integer memberNumber,
            GuardianRequest guardian,
            FamilyGroupRequest familyGroup) {
    }

    /** @param personId persona ya registrada; {@code null} para crear una con {@code person} */
    public record GuardianRequest(Integer personId, PersonData person, String relationship) {
    }

    public record FamilyGroupRequest(Integer id, String name) {
    }

    public record MemberResponse(
            Integer id,
            Integer memberNumber,
            MemberStatus status,
            LocalDate joinedOn,
            PersonRef person,
            CategoryRef category,
            FamilyGroupRef familyGroup) {
    }

    public record PersonRef(Integer id, String firstName, String lastName) {
    }

    public record CategoryRef(Integer id, String name) {
    }

    public record FamilyGroupRef(Integer id, String name) {
    }

    /**
     * Ficha del socio (US-3).
     *
     * @param leftOn      fecha de baja; {@code null} si está activo
     * @param isMinor     menor de edad hoy en Argentina; sin fecha de nacimiento, {@code false}
     * @param familyGroup {@code null} si no pertenece a ninguno
     */
    public record MemberProfileResponse(
            Integer id,
            Integer memberNumber,
            MemberStatus status,
            LocalDate joinedOn,
            LocalDate leftOn,
            @JsonProperty("isMinor") boolean isMinor,
            ProfilePerson person,
            ProfileCategory category,
            ProfileFamilyGroup familyGroup) {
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

    /** @param isActive {@code false} si la categoría ya no está vigente */
    public record ProfileCategory(Integer id, String name, @JsonProperty("isActive") boolean isActive) {
    }

    /** @param members los otros socios del grupo, activos e inactivos, por apellido y nombre */
    public record ProfileFamilyGroup(Integer id, String name, List<ProfileGroupMember> members) {
    }

    public record ProfileGroupMember(
            Integer id,
            Integer memberNumber,
            String firstName,
            String lastName,
            String documentNumber,
            MemberStatus status) {
    }

    /** Un socio del listado (US-2). */
    public record MemberListItem(
            Integer id,
            Integer memberNumber,
            String firstName,
            String lastName,
            DocumentType documentType,
            String documentNumber,
            ProfileCategory category,
            MemberStatus status) {
    }

    /** @param total socios que coinciden con la búsqueda y los filtros, no solo los de la página */
    public record MemberPage(List<MemberListItem> items, int page, int size, long total) {
    }

    public record NextNumberResponse(Integer memberNumber) {
    }

    public record EnrollmentFeeResponse(BigDecimal amount) {
    }
}
