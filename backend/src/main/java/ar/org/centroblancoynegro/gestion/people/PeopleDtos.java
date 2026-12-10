package ar.org.centroblancoynegro.gestion.people;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.LocalDate;

/** Respuestas de {@code /api/people} y los datos de una persona que reciben las altas. */
public final class PeopleDtos {

    private PeopleDtos() {
    }

    /**
     * Una persona del buscador, con los roles que ya tiene en el club.
     *
     * @param address    lo muestra la persona elegida para vincular a un tercero (US-64)
     * @param member     {@code null} si no es ni fue socia
     * @param thirdParty {@code null} si no es tercero
     * @param isGuardian responsable de un socio activo (US-25)
     * @param isCollector si es cobrador activo (US-96 avisa si se le da el rol sin serlo)
     * @param user       su usuario, activo o desactivado; {@code null} si no tiene (US-96)
     */
    public record PersonSearchResult(
            Integer id,
            String firstName,
            String lastName,
            String documentType,
            String documentNumber,
            LocalDate birthDate,
            String email,
            String phone,
            String address,
            MemberSummary member,
            @JsonProperty("isTeacher") boolean isTeacher,
            @JsonProperty("isGuardian") boolean isGuardian,
            ThirdPartySummary thirdParty,
            @JsonProperty("isCollector") boolean isCollector,
            UserSummary user) {
    }

    /**
     * Datos de una persona en un pedido: los de una persona nueva, los que se
     * completan de una existente o los que la corrigen. Se validan con
     * {@link PersonValidation}.
     */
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

    /** @param status {@code ACTIVE} o {@code INACTIVE} (dado de baja) */
    public record MemberSummary(Integer id, Integer memberNumber, String status) {
    }

    public record ThirdPartySummary(Integer id, String legalName) {
    }

    public record UserSummary(Integer id, @JsonProperty("isActive") boolean isActive) {
    }
}
