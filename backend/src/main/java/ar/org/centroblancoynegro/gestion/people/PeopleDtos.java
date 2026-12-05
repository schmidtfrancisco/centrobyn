package ar.org.centroblancoynegro.gestion.people;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.LocalDate;

/** Respuestas de {@code /api/people}. */
public final class PeopleDtos {

    private PeopleDtos() {
    }

    /**
     * Una persona del buscador, con los roles que ya tiene en el club.
     *
     * @param address    lo muestra la persona elegida para vincular a un tercero (US-64)
     * @param member     {@code null} si no es ni fue socia
     * @param thirdParty {@code null} si no es tercero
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
            ThirdPartySummary thirdParty) {
    }

    /** @param status {@code ACTIVE} o {@code INACTIVE} (dado de baja) */
    public record MemberSummary(Integer id, Integer memberNumber, String status) {
    }

    public record ThirdPartySummary(Integer id, String legalName) {
    }
}
