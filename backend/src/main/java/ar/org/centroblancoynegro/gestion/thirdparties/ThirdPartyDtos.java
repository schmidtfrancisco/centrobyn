package ar.org.centroblancoynegro.gestion.thirdparties;

import ar.org.centroblancoynegro.gestion.people.DocumentType;
import ar.org.centroblancoynegro.gestion.people.Person;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/** Cuerpos de pedido y respuesta de {@code /api/third-parties}. */
public final class ThirdPartyDtos {

    private ThirdPartyDtos() {
    }

    /**
     * Alta y edición llevan los mismos datos. Con {@code personId}, el email,
     * teléfono y dirección se ignoran y quedan vacíos.
     */
    public record ThirdPartyRequest(
            String legalName,
            String taxId,
            Integer personId,
            String email,
            String phone,
            String address,
            String notes) {
    }

    /** Un tercero del listado. */
    public record ThirdPartyListItem(
            Integer id,
            String legalName,
            String taxId,
            PersonSummary person,
            @JsonProperty("isActive") boolean isActive) {
    }

    public record PersonSummary(Integer id, String firstName, String lastName) {
    }

    /** @param total terceros que coinciden con la búsqueda, no solo los de la página */
    public record ThirdPartyPage(List<ThirdPartyListItem> items, int page, int size, long total) {
    }

    /**
     * Un tercero con todos sus datos. Si está vinculado, {@code email},
     * {@code phone} y {@code address} son nulos y el contacto está en {@code person}.
     */
    public record ThirdPartyResponse(
            Integer id,
            String legalName,
            String taxId,
            String email,
            String phone,
            String address,
            String notes,
            @JsonProperty("isActive") boolean isActive,
            LinkedPerson person) {

        static ThirdPartyResponse of(ThirdParty thirdParty) {
            return new ThirdPartyResponse(
                    thirdParty.getId(),
                    thirdParty.getLegalName(),
                    thirdParty.getTaxId(),
                    thirdParty.getEmail(),
                    thirdParty.getPhone(),
                    thirdParty.getAddress(),
                    thirdParty.getNotes(),
                    thirdParty.isActive(),
                    LinkedPerson.of(thirdParty.getPerson()));
        }
    }

    /** La persona vinculada, con su contacto, que es el que se muestra para el tercero. */
    public record LinkedPerson(
            Integer id,
            String firstName,
            String lastName,
            DocumentType documentType,
            String documentNumber,
            String email,
            String phone,
            String address) {

        static LinkedPerson of(Person person) {
            return person == null ? null : new LinkedPerson(
                    person.getId(),
                    person.getFirstName(),
                    person.getLastName(),
                    person.getDocumentType(),
                    person.getDocumentNumber(),
                    person.getEmail(),
                    person.getPhone(),
                    person.getAddress());
        }
    }
}
