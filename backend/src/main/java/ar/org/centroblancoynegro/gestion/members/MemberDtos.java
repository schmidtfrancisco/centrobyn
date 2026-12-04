package ar.org.centroblancoynegro.gestion.members;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Cuerpos de pedido y respuesta de {@code /api/members}. */
public final class MemberDtos {

    private MemberDtos() {
    }

    /**
     * Alta de socio.
     *
     * @param personId    persona ya registrada; {@code null} para crear una con {@code person}
     * @param person      con {@code personId}, solo completa los datos que la persona no tiene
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

    /** Datos de una persona. En el responsable no se usa la dirección. */
    public record PersonData(
            String firstName,
            String lastName,
            String documentType,
            String documentNumber,
            LocalDate birthDate,
            String email,
            String phone,
            String address) {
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

    public record NextNumberResponse(Integer memberNumber) {
    }

    public record EnrollmentFeeResponse(BigDecimal amount) {
    }
}
