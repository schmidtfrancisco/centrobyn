package ar.org.centroblancoynegro.gestion.users;

import ar.org.centroblancoynegro.gestion.people.PeopleDtos.MemberSummary;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.util.List;

/** Cuerpos de pedido y respuesta de {@code /api/users}. */
public final class UserDtos {

    private UserDtos() {
    }

    /**
     * Alta de usuario.
     *
     * @param personId persona ya registrada; {@code null} para crear una con {@code person}
     * @param person   persona nueva, que se crea en la misma operación que el usuario
     * @param roles    al menos uno de {@link UserRole#ASSIGNABLE}
     */
    public record CreateUserRequest(Integer personId, NewPerson person, String email, List<String> roles) {
    }

    /** Persona nueva: nombre y apellido obligatorios; el documento, opcional. */
    public record NewPerson(String firstName, String lastName, String documentType, String documentNumber) {
    }

    public record UpdateUserRequest(String email, List<String> roles) {
    }

    /**
     * Un usuario del listado; también la respuesta de cada acción.
     *
     * @param roles       en el orden del enum
     * @param lockedUntil instante, o {@code null}
     * @param lastLoginAt instante, o {@code null} si nunca entró
     */
    public record UserResponse(
            Integer id,
            String email,
            List<String> roles,
            UserStatus status,
            Instant lockedUntil,
            Instant lastLoginAt,
            UserPerson person) {
    }

    /**
     * @param member      {@code null} si no es ni fue socia
     * @param isCollector si es cobrador activo: sin eso, el rol de cobrador no ve ninguna cartera
     */
    public record UserPerson(
            Integer id,
            String firstName,
            String lastName,
            String documentType,
            String documentNumber,
            MemberSummary member,
            @JsonProperty("isCollector") boolean isCollector) {
    }
}
