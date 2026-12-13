package ar.org.centroblancoynegro.gestion.people;

import ar.org.centroblancoynegro.gestion.people.PeopleDtos.PersonData;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiExceptionHandler;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Junta los campos faltantes o inválidos de un pedido, con su ruta
 * ({@code person.birthDate}), y los informa juntos en un {@code VALIDATION_ERROR}.
 * Las reglas de los datos de una persona son las del alta de socio (US-1); las
 * reusan los otros roles que crean o corrigen personas (US-25).
 */
public final class PersonValidation {

    public static final int NAME_MAX = 60;
    public static final int DOCUMENT_MAX = 20;
    public static final int EMAIL_MAX = 120;
    public static final int PHONE_MAX = 30;
    public static final int ADDRESS_MAX = 150;
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final PersonData EMPTY = new PersonData(null, null, null, null, null, null, null, null);

    private final LocalDate today;
    private final List<String> fields = new ArrayList<>();

    public PersonValidation(LocalDate today) {
        this.today = today;
    }

    public void invalid(String field) {
        if (!fields.contains(field)) {
            fields.add(field);
        }
    }

    public void throwIfInvalid() {
        if (!fields.isEmpty()) {
            throw new ApiException(ApiExceptionHandler.validationError(fields));
        }
    }

    /**
     * Datos completos de una persona: nombre, apellido, documento y fecha de
     * nacimiento son obligatorios. Un responsable además necesita mail y
     * teléfono, y no se le guarda la dirección.
     */
    public Person.Data person(String prefix, PersonData data, boolean contactRequired) {
        PersonData source = data == null ? EMPTY : data;
        String firstName = required(prefix + ".firstName", source.firstName(), NAME_MAX);
        String lastName = required(prefix + ".lastName", source.lastName(), NAME_MAX);
        DocumentType documentType = documentType(prefix + ".documentType", source.documentType());
        String documentNumber = document(prefix + ".documentNumber", source.documentNumber(), true);
        LocalDate birthDate = birthDate(prefix + ".birthDate", source.birthDate(), true);
        String email = email(prefix + ".email", source.email(), contactRequired);
        String phone = contactRequired ? required(prefix + ".phone", source.phone(), PHONE_MAX)
                : optional(prefix + ".phone", source.phone(), PHONE_MAX);
        String address = contactRequired ? null : optional(prefix + ".address", source.address(), ADDRESS_MAX);
        return new Person.Data(firstName, lastName, documentType, documentNumber, birthDate, email, phone,
                address);
    }

    /**
     * Datos completos de un responsable (US-9): como en el alta de socio, con
     * mail, teléfono y fecha de nacimiento obligatorios; la dirección es opcional.
     */
    public Person.Data guardian(String prefix, PersonData data) {
        PersonData source = data == null ? EMPTY : data;
        Person.Data person = person(prefix, source, true);
        String address = optional(prefix + ".address", source.address(), ADDRESS_MAX);
        return new Person.Data(person.firstName(), person.lastName(), person.documentType(),
                person.documentNumber(), person.birthDate(), person.email(), person.phone(), address);
    }

    /**
     * Persona existente que va a ser responsable (US-9): de la fecha de
     * nacimiento, el mail y el teléfono, solo se toman los que le faltan, y
     * son obligatorios. Lo que ya tiene no se cambia. Devuelve los datos para
     * {@link Person#completeWith}.
     */
    public Person.Data guardianCompletion(String prefix, Person existing, LocalDate birthDate, String email,
                                          String phone) {
        LocalDate newBirthDate = existing.getBirthDate() == null
                ? birthDate(prefix + ".birthDate", birthDate, true) : null;
        String newEmail = existing.getEmail() == null ? email(prefix + ".email", email, true) : null;
        String newPhone = existing.getPhone() == null ? required(prefix + ".phone", phone, PHONE_MAX) : null;
        return new Person.Data(existing.getFirstName(), existing.getLastName(), existing.getDocumentType(), null,
                newBirthDate, newEmail, newPhone, null);
    }

    /**
     * Persona existente: lo que trae el pedido solo completa los datos
     * vacíos. Si no tiene documento o fecha de nacimiento, hay que traerlos.
     */
    public Person.Data completion(String prefix, Person existing, PersonData data) {
        PersonData source = data == null ? EMPTY : data;
        boolean needsDocument = existing.getDocumentNumber() == null;
        boolean needsBirthDate = existing.getBirthDate() == null;
        DocumentType documentType = needsDocument ? documentType(prefix + ".documentType", source.documentType())
                : existing.getDocumentType();
        String documentNumber = needsDocument ? document(prefix + ".documentNumber", source.documentNumber(), true)
                : null;
        LocalDate birthDate = needsBirthDate ? birthDate(prefix + ".birthDate", source.birthDate(), true) : null;
        String email = existing.getEmail() == null ? email(prefix + ".email", source.email(), false) : null;
        String phone = existing.getPhone() == null ? optional(prefix + ".phone", source.phone(), PHONE_MAX) : null;
        String address = existing.getAddress() == null
                ? optional(prefix + ".address", source.address(), ADDRESS_MAX) : null;
        return new Person.Data(existing.getFirstName(), existing.getLastName(), documentType, documentNumber,
                birthDate, email, phone, address);
    }

    public String required(String field, String value, int max) {
        String clean = clean(value);
        if (clean == null || clean.length() > max) {
            invalid(field);
        }
        return clean;
    }

    public String optional(String field, String value, int max) {
        String clean = clean(value);
        if (clean != null && clean.length() > max) {
            invalid(field);
        }
        return clean;
    }

    /** Sin tipo, DNI (el valor por defecto de la base). */
    DocumentType documentType(String field, String value) {
        String clean = clean(value);
        if (clean == null) {
            return DocumentType.DNI;
        }
        try {
            return DocumentType.valueOf(clean.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            invalid(field);
            return null;
        }
    }

    /** Sin puntos ni espacios y en mayúsculas: "31.204.660" y "31204660" son el mismo documento. */
    String document(String field, String value, boolean isRequired) {
        String clean = clean(value);
        String normalized = clean == null ? null : clean.replace(".", "").replace(" ", "").toUpperCase(Locale.ROOT);
        if ((normalized == null || normalized.isEmpty()) ? isRequired : normalized.length() > DOCUMENT_MAX) {
            invalid(field);
        }
        return normalized == null || normalized.isEmpty() ? null : normalized;
    }

    LocalDate birthDate(String field, LocalDate value, boolean isRequired) {
        if (value == null ? isRequired : value.isAfter(today)) {
            invalid(field);
        }
        return value;
    }

    String email(String field, String value, boolean isRequired) {
        String clean = clean(value);
        if (clean == null ? isRequired : clean.length() > EMAIL_MAX || !EMAIL.matcher(clean).matches()) {
            invalid(field);
        }
        return clean;
    }

    /** Sin espacios alrededor; vacío o solo espacios cuenta como faltante. */
    public static String clean(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.strip();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
