package ar.org.centroblancoynegro.gestion.members;

import ar.org.centroblancoynegro.gestion.members.MemberDtos.ProfilePerson;
import ar.org.centroblancoynegro.gestion.people.PeopleDtos.PersonData;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.LocalDate;
import java.util.List;

/** Pedidos y respuestas de {@code /api/members/{memberId}/guardians} (US-9). */
public final class GuardianDtos {

    private GuardianDtos() {
    }

    /**
     * Un responsable del socio.
     *
     * @param id         el del vínculo, no el de la persona
     * @param otherRoles los roles vigentes de la persona además de ser responsable, en el orden del enum
     * @param guardianOf todos los socios de los que es responsable, este incluido, por apellido y nombre
     */
    public record GuardianResponse(
            Integer id,
            String relationship,
            @JsonProperty("isPrimary") boolean isPrimary,
            ProfilePerson person,
            List<GuardianRole> otherRoles,
            List<GuardedMember> guardianOf) {
    }

    public record GuardedMember(Integer memberId, String firstName, String lastName) {
    }

    /**
     * Vincular un responsable: va {@code personId} o {@code person}, uno de los dos.
     *
     * @param personId            persona ya registrada
     * @param person              persona nueva, que se crea en la misma operación
     * @param complete            con {@code personId}: los datos que le faltan a la persona
     * @param allowDuplicateEmail crear la persona aunque otra ya tenga ese mail; sin valor, {@code false}
     */
    public record LinkGuardianRequest(
            Integer personId,
            PersonData person,
            CompleteData complete,
            String relationship,
            Boolean allowDuplicateEmail) {
    }

    /** Datos que se completan en una persona existente; los que ya tiene se ignoran. */
    public record CompleteData(LocalDate birthDate, String email, String phone) {
    }

    /** @param person los datos corregidos de la persona: cambian en todos sus roles */
    public record UpdateGuardianRequest(PersonData person, String relationship) {
    }
}
