package ar.org.centroblancoynegro.gestion.users;

import ar.org.centroblancoynegro.gestion.auth.LoginUserDetailsService;
import ar.org.centroblancoynegro.gestion.auth.UserSessions;
import ar.org.centroblancoynegro.gestion.people.DocumentType;
import ar.org.centroblancoynegro.gestion.people.Person;
import ar.org.centroblancoynegro.gestion.people.PersonRepository;
import ar.org.centroblancoynegro.gestion.users.UserDtos.CreateUserRequest;
import ar.org.centroblancoynegro.gestion.users.UserDtos.NewPerson;
import ar.org.centroblancoynegro.gestion.users.UserDtos.UpdateUserRequest;
import ar.org.centroblancoynegro.gestion.users.UserDtos.UserResponse;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiExceptionHandler;
import ar.org.centroblancoynegro.gestion.web.ApiProblem;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Administración de usuarios y roles (US-96).
 *
 * <p>Un usuario no se borra: se desactiva. Lo que registró (pagos, gastos,
 * anulaciones) sigue apuntando a él. Las sesiones viven en memoria: desactivar
 * o cambiar los roles las cierra, así al volver a entrar se leen los datos nuevos.
 */
@Service
public class UserService {

    private static final int NAME_MAX = 60;
    private static final int DOCUMENT_MAX = 20;
    private static final int EMAIL_MAX = 120;
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private final UserRepository users;
    private final UserQueryRepository queries;
    private final PersonRepository people;
    private final PasswordLinks passwordLinks;
    private final UserSessions sessions;

    public UserService(UserRepository users, UserQueryRepository queries, PersonRepository people,
                       PasswordLinks passwordLinks, UserSessions sessions) {
        this.users = users;
        this.queries = queries;
        this.people = people;
        this.passwordLinks = passwordLinks;
        this.sessions = sessions;
    }

    @Transactional(readOnly = true)
    public List<UserResponse> findAll() {
        return queries.findAll();
    }

    // ---- Alta ----------------------------------------------------------------

    /**
     * Verifica todo antes de escribir, en este orden: datos faltantes o
     * inválidos, persona que ya tiene usuario, documento repetido de la persona
     * nueva y correo repetido. Persona nueva y usuario se crean en la misma
     * transacción: si falla el usuario, tampoco queda la persona.
     *
     * <p>El usuario nace sin contraseña, y queda en cola el correo de invitación.
     */
    @Transactional
    public UserResponse create(CreateUserRequest request) {
        List<String> fields = new ArrayList<>();
        Person existing = null;
        Person.Data newPerson = null;
        if (request.personId() != null) {
            existing = people.findById(request.personId()).orElse(null);
            if (existing == null) {
                fields.add("personId");
            }
        } else if (request.person() != null) {
            newPerson = validatePerson(request.person(), fields);
        } else {
            fields.add("personId");
        }
        String email = validateEmail(request.email(), fields);
        Set<UserRole> roles = validateRoles(request.roles(), fields);
        throwIfInvalid(fields);

        if (existing != null) {
            users.findByPersonId(existing.getId()).ifPresent(other -> {
                throw personAlreadyHasUser(other);
            });
        }
        if (newPerson != null && newPerson.documentNumber() != null) {
            people.findByDocumentTypeAndDocumentNumber(newPerson.documentType(), newPerson.documentNumber())
                    .ifPresent(other -> {
                        throw duplicateDocument(other);
                    });
        }
        checkEmailIsFree(email, null);

        Person person = existing != null ? existing : people.save(new Person(newPerson));
        User user = flushed(new User(person, email, roles));
        passwordLinks.send(user);
        users.flush();
        return find(user.getId());
    }

    // ---- Editar --------------------------------------------------------------

    /**
     * Cambia el correo y los roles. Un correo nuevo anula el enlace pendiente;
     * roles nuevos cierran las sesiones abiertas del usuario.
     *
     * @param currentUserId quien edita: no puede quitarse el rol de administrador
     */
    @Transactional
    public UserResponse update(Integer id, UpdateUserRequest request, Integer currentUserId) {
        User user = findEntity(id);
        List<String> fields = new ArrayList<>();
        String email = validateEmail(request.email(), fields);
        Set<UserRole> roles = validateRoles(request.roles(), fields);
        throwIfInvalid(fields);

        if (Objects.equals(id, currentUserId) && !roles.contains(UserRole.ADMIN)) {
            throw new ApiException(ApiProblem.of(409, "No podés quitarte el rol de administrador",
                    "CANNOT_REMOVE_OWN_ADMIN"));
        }
        checkEmailIsFree(email, id);

        user.changeEmail(email);
        boolean rolesChanged = user.replaceRoles(roles);
        flushed(user);
        if (rolesChanged) {
            sessions.closeAll(id);
        }
        return find(id);
    }

    // ---- Desactivar y reactivar ----------------------------------------------

    /** No puede entrar, y sus sesiones abiertas se cierran en ese momento. Desactivar uno inactivo no hace nada. */
    @Transactional
    public UserResponse deactivate(Integer id, Integer currentUserId) {
        if (Objects.equals(id, currentUserId)) {
            throw new ApiException(ApiProblem.of(409, "No podés desactivar tu propio usuario",
                    "CANNOT_DEACTIVATE_SELF"));
        }
        User user = findEntity(id);
        user.deactivate();
        flushed(user);
        sessions.closeAll(id);
        return find(id);
    }

    /** Vuelve a entrar con la contraseña que tenía; si nunca la definió, queda sin activar. */
    @Transactional
    public UserResponse reactivate(Integer id) {
        User user = findEntity(id);
        user.reactivate();
        flushed(user);
        return find(id);
    }

    // ---- Ayudar a entrar -----------------------------------------------------

    /** Puede entrar en ese momento, y sus intentos fallidos vuelven a cero. */
    @Transactional
    public UserResponse unlock(Integer id) {
        User user = findEntity(id);
        user.unlock();
        flushed(user);
        return find(id);
    }

    /**
     * Encola un correo con un enlace nuevo: invitación si no tiene contraseña,
     * cambio de contraseña si la tiene. El enlace anterior deja de servir; la
     * contraseña actual sigue sirviendo hasta que use el nuevo.
     */
    @Transactional
    public UserResponse sendLink(Integer id) {
        User user = findEntity(id);
        if (!user.isActive()) {
            throw new ApiException(ApiProblem.of(409, "El usuario está desactivado", "USER_INACTIVE"));
        }
        passwordLinks.send(user);
        flushed(user);
        return find(id);
    }

    // ---- Validaciones --------------------------------------------------------

    /** Nombre y apellido obligatorios; sin tipo de documento, DNI (el valor por defecto de la base). */
    private static Person.Data validatePerson(NewPerson person, List<String> fields) {
        String firstName = clean(person.firstName());
        if (firstName == null || firstName.length() > NAME_MAX) {
            fields.add("person.firstName");
        }
        String lastName = clean(person.lastName());
        if (lastName == null || lastName.length() > NAME_MAX) {
            fields.add("person.lastName");
        }
        DocumentType documentType = DocumentType.DNI;
        String type = clean(person.documentType());
        if (type != null) {
            try {
                documentType = DocumentType.valueOf(type.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                fields.add("person.documentType");
            }
        }
        // Sin puntos ni espacios y en mayúsculas: "31.204.660" y "31204660" son el mismo documento.
        String documentNumber = clean(person.documentNumber());
        if (documentNumber != null) {
            documentNumber = documentNumber.replace(".", "").replace(" ", "").toUpperCase(Locale.ROOT);
            if (documentNumber.length() > DOCUMENT_MAX) {
                fields.add("person.documentNumber");
            }
        }
        return new Person.Data(firstName, lastName, documentType, documentNumber, null, null, null, null);
    }

    private static String validateEmail(String value, List<String> fields) {
        String email = clean(value);
        if (email == null || email.length() > EMAIL_MAX || !EMAIL.matcher(email).matches()) {
            fields.add("email");
        }
        return email;
    }

    /** Al menos uno, y solo los que se asignan desde acá. Repetidos cuentan una vez. */
    private static Set<UserRole> validateRoles(List<String> values, List<String> fields) {
        Set<UserRole> roles = EnumSet.noneOf(UserRole.class);
        boolean valid = values != null && !values.isEmpty();
        if (valid) {
            for (String value : values) {
                UserRole role = parseRole(value);
                if (role == null || !UserRole.ASSIGNABLE.contains(role)) {
                    valid = false;
                    break;
                }
                roles.add(role);
            }
        }
        if (!valid) {
            fields.add("roles");
        }
        return roles;
    }

    private static UserRole parseRole(String value) {
        if (value == null) {
            return null;
        }
        try {
            return UserRole.valueOf(value);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static void throwIfInvalid(List<String> fields) {
        if (!fields.isEmpty()) {
            throw new ApiException(ApiExceptionHandler.validationError(fields));
        }
    }

    /** El correo es único sin importar mayúsculas, entre todos los usuarios, activos o no. */
    private void checkEmailIsFree(String email, Integer ownId) {
        users.findForLogin(LoginUserDetailsService.normalizeEmail(email))
                .filter(other -> !Objects.equals(other.getId(), ownId))
                .ifPresent(other -> {
                    Map<String, Object> holder = new LinkedHashMap<>();
                    holder.put("id", other.getId());
                    holder.put("firstName", other.getPerson().getFirstName());
                    holder.put("lastName", other.getPerson().getLastName());
                    throw new ApiException(new ApiProblem(409, "El correo ya lo usa otro usuario",
                            "DUPLICATE_EMAIL", Map.of("user", holder)));
                });
    }

    private static ApiException personAlreadyHasUser(User other) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("id", other.getId());
        summary.put("isActive", other.isActive());
        return new ApiException(new ApiProblem(409, "La persona ya tiene usuario", "PERSON_ALREADY_HAS_USER",
                Map.of("user", summary)));
    }

    /** Mismo rechazo que el alta de socio (US-1). */
    private static ApiException duplicateDocument(Person other) {
        Map<String, Object> holder = new LinkedHashMap<>();
        holder.put("id", other.getId());
        holder.put("firstName", other.getFirstName());
        holder.put("lastName", other.getLastName());
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("fields", List.of("person.documentNumber"));
        details.put("person", holder);
        return new ApiException(new ApiProblem(409, "Ya existe una persona con ese documento",
                "DUPLICATE_DOCUMENT", details));
    }

    /**
     * Guarda y baja los cambios a la base, para que un choque con otra operación
     * simultánea (correo o persona repetidos) se rechace acá y no al confirmar.
     */
    private User flushed(User user) {
        try {
            return users.saveAndFlush(user);
        } catch (DataIntegrityViolationException exception) {
            String message = String.valueOf(exception.getMostSpecificCause().getMessage());
            if (message.contains("ux_users_email")) {
                throw new ApiException(ApiProblem.of(409, "El correo ya lo usa otro usuario", "DUPLICATE_EMAIL"));
            }
            if (message.contains("ux_users_person")) {
                throw new ApiException(ApiProblem.of(409, "La persona ya tiene usuario", "PERSON_ALREADY_HAS_USER"));
            }
            throw exception;
        }
    }

    private User findEntity(Integer id) {
        return users.findById(id).orElseThrow(UserService::notFound);
    }

    private UserResponse find(Integer id) {
        return queries.findById(id).orElseThrow(UserService::notFound);
    }

    private static ApiException notFound() {
        return new ApiException(ApiProblem.of(404, "El usuario no existe", "USER_NOT_FOUND"));
    }

    /** Sin espacios alrededor; vacío o solo espacios cuenta como faltante ({@code null}). */
    private static String clean(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.strip();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
