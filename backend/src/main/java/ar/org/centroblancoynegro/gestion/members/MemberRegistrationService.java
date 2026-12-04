package ar.org.centroblancoynegro.gestion.members;

import ar.org.centroblancoynegro.gestion.familygroups.FamilyGroup;
import ar.org.centroblancoynegro.gestion.familygroups.FamilyGroupRepository;
import ar.org.centroblancoynegro.gestion.membercategories.MemberCategory;
import ar.org.centroblancoynegro.gestion.membercategories.MemberCategoryRepository;
import ar.org.centroblancoynegro.gestion.members.EnrollmentChargeRepository.BillingPeriod;
import ar.org.centroblancoynegro.gestion.members.EnrollmentChargeRepository.EnrollmentConcept;
import ar.org.centroblancoynegro.gestion.members.MemberDtos.CategoryRef;
import ar.org.centroblancoynegro.gestion.members.MemberDtos.EnrollmentFeeResponse;
import ar.org.centroblancoynegro.gestion.members.MemberDtos.FamilyGroupRef;
import ar.org.centroblancoynegro.gestion.members.MemberDtos.FamilyGroupRequest;
import ar.org.centroblancoynegro.gestion.members.MemberDtos.GuardianRequest;
import ar.org.centroblancoynegro.gestion.members.MemberDtos.MemberRequest;
import ar.org.centroblancoynegro.gestion.members.MemberDtos.MemberResponse;
import ar.org.centroblancoynegro.gestion.members.MemberDtos.NextNumberResponse;
import ar.org.centroblancoynegro.gestion.members.MemberDtos.PersonData;
import ar.org.centroblancoynegro.gestion.members.MemberDtos.PersonRef;
import ar.org.centroblancoynegro.gestion.people.DocumentType;
import ar.org.centroblancoynegro.gestion.people.Person;
import ar.org.centroblancoynegro.gestion.people.PersonRepository;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiExceptionHandler;
import ar.org.centroblancoynegro.gestion.web.ApiProblem;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.Period;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Alta de socio (US-1). Todo el alta corre en una transacción: si falla
 * cualquier paso no queda ni la persona, ni el socio, ni el responsable, ni el
 * grupo, ni el cargo de inscripción.
 *
 * <p>No emite la cuota societaria (la emite la facturación mensual) ni escribe
 * en las bitácoras de estado y categoría: el historial arranca con el primer cambio.
 */
@Service
public class MemberRegistrationService {

    static final int ADULT_AGE = 18;

    private static final int NAME_MAX = 60;
    private static final int DOCUMENT_MAX = 20;
    private static final int EMAIL_MAX = 120;
    private static final int PHONE_MAX = 30;
    private static final int ADDRESS_MAX = 150;
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final Locale SPANISH = Locale.forLanguageTag("es-AR");

    private final MemberRepository members;
    private final MemberGuardianRepository guardians;
    private final PersonRepository people;
    private final MemberCategoryRepository categories;
    private final FamilyGroupRepository familyGroups;
    private final EnrollmentChargeRepository enrollment;
    private final Clock clock;

    public MemberRegistrationService(MemberRepository members,
                                     MemberGuardianRepository guardians,
                                     PersonRepository people,
                                     MemberCategoryRepository categories,
                                     FamilyGroupRepository familyGroups,
                                     EnrollmentChargeRepository enrollment,
                                     Clock clock) {
        this.members = members;
        this.guardians = guardians;
        this.people = people;
        this.categories = categories;
        this.familyGroups = familyGroups;
        this.enrollment = enrollment;
        this.clock = clock;
    }

    // ---- Consultas del formulario --------------------------------------------

    /** El siguiente al más alto registrado, contando los dados de baja: no se rellenan huecos. */
    @Transactional(readOnly = true)
    public NextNumberResponse nextNumber() {
        Integer max = members.findMaxMemberNumber();
        return new NextNumberResponse(max == null ? 1 : max + 1);
    }

    /** Precio vigente del concepto de inscripción; si no se puede usar, el mismo error que el alta. */
    @Transactional(readOnly = true)
    public EnrollmentFeeResponse enrollmentFee() {
        return new EnrollmentFeeResponse(usableEnrollmentConcept(today()).amount());
    }

    // ---- Alta ----------------------------------------------------------------

    /**
     * Verifica todo antes de escribir, en este orden: datos faltantes o
     * inválidos, fecha de alta futura, persona ya socia, categoría inactiva,
     * número repetido, documento repetido, responsable de un menor, y por
     * último la inscripción (concepto y período).
     */
    @Transactional
    public MemberResponse register(MemberRequest request) {
        LocalDate today = today();
        Person existing = request.personId() == null ? null : people.findById(request.personId()).orElse(null);
        Person existingGuardian = guardianPersonId(request) == null ? null
                : people.findById(guardianPersonId(request)).orElse(null);
        FamilyGroup chosenGroup = familyGroupId(request) == null ? null
                : familyGroups.findById(familyGroupId(request)).orElse(null);
        MemberCategory category = request.categoryId() == null ? null
                : categories.findById(request.categoryId()).orElse(null);

        // 1. Datos faltantes o inválidos.
        Validation validation = new Validation(today);
        if (request.personId() != null && existing == null) {
            validation.invalid("personId");
        }
        Person.Data personData = existing != null
                ? validation.completion("person", existing, request.person())
                : request.personId() == null ? validation.newPerson("person", request.person(), false) : null;
        if (request.categoryId() == null || category == null) {
            validation.invalid("categoryId");
        }
        if (request.joinedOn() == null) {
            validation.invalid("joinedOn");
        }
        if (request.memberNumber() == null || request.memberNumber() <= 0) {
            validation.invalid("memberNumber");
        }
        Person.Data guardianData = null;
        String relationship = null;
        GuardianRequest guardian = request.guardian();
        if (guardian != null) {
            if (guardian.personId() != null) {
                if (existingGuardian == null) {
                    validation.invalid("guardian.personId");
                }
            } else {
                guardianData = validation.newPerson("guardian.person", guardian.person(), true);
            }
            relationship = validation.optional("guardian.relationship", guardian.relationship(),
                    MemberGuardian.RELATIONSHIP_MAX);
        }
        String newGroupName = null;
        FamilyGroupRequest group = request.familyGroup();
        if (group != null) {
            if (group.id() != null) {
                if (chosenGroup == null || !chosenGroup.isActive()) {
                    validation.invalid("familyGroup.id");
                }
            } else {
                newGroupName = validation.required("familyGroup.name", group.name(), FamilyGroup.NAME_MAX);
            }
        }
        validation.throwIfInvalid();

        // 2. Fecha de alta: hoy o anterior.
        if (request.joinedOn().isAfter(today)) {
            throw new ApiException(ApiProblem.of(400, "La fecha de alta no puede ser posterior a hoy",
                    "FUTURE_JOIN_DATE"));
        }

        // 3. La persona elegida ya es socia, activa o dada de baja.
        if (existing != null) {
            members.findByPersonId(existing.getId()).ifPresent(MemberRegistrationService::alreadyMember);
        }

        // 4. La categoría pudo desactivarse después de abrir el formulario.
        if (!category.isActive()) {
            throw new ApiException(ApiProblem.of(409, "La categoría está desactivada", "CATEGORY_INACTIVE"));
        }

        // 5. El número no se repite, aunque el otro socio esté dado de baja.
        if (members.existsByMemberNumber(request.memberNumber())) {
            throw duplicateNumber();
        }

        // 6. Documento repetido: el del socio (nuevo o completado) y el del responsable nuevo.
        boolean completesDocument = existing != null && existing.getDocumentNumber() == null;
        if (existing == null || completesDocument) {
            checkDocument("person.documentNumber", personData, existing);
        }
        if (guardianData != null) {
            checkDocument("guardian.person.documentNumber", guardianData, null);
            if (personData != null && sameDocument(personData, guardianData)) {
                throw new ApiException(ApiExceptionHandler.validationError(
                        List.of("guardian.person.documentNumber")));
            }
        }

        // 7. Un menor necesita responsable; el responsable es otra persona y es mayor.
        LocalDate birthDate = existing != null && existing.getBirthDate() != null
                ? existing.getBirthDate() : personData.birthDate();
        boolean minor = isMinor(birthDate, today);
        if (minor && guardian == null) {
            throw new ApiException(ApiProblem.of(400, "Un socio menor de edad necesita un responsable",
                    "GUARDIAN_REQUIRED"));
        }
        if (guardian != null) {
            checkGuardian(existing, existingGuardian, guardianData, today);
        }

        // 8. Inscripción: concepto usable y período del mes abierto.
        EnrollmentConcept concept = null;
        BillingPeriod period = null;
        if (category.isChargesEnrollment()) {
            concept = usableEnrollmentConcept(today);
            period = openPeriod(today);
        }

        // ---- Escrituras ----
        Person person = existing;
        if (person == null) {
            person = people.save(new Person(personData));
        } else if (personData != null) {
            person.completeWith(personData);
        }
        Person guardianPerson = existingGuardian;
        if (guardianData != null) {
            guardianPerson = people.save(new Person(guardianData));
        }
        FamilyGroup familyGroup = newGroupName != null ? familyGroups.save(new FamilyGroup(newGroupName))
                : chosenGroup;

        Member member = new Member(person, request.memberNumber(), category, request.joinedOn(), familyGroup);
        try {
            member = members.saveAndFlush(member);
        } catch (DataIntegrityViolationException exception) {
            throw translate(exception);
        }
        if (guardianPerson != null) {
            guardians.save(MemberGuardian.primary(member, guardianPerson, relationship));
        }

        // Los cargos de cero no se emiten. El de un menor va a nombre de su responsable principal.
        if (concept != null && concept.amount().signum() > 0) {
            Person billedTo = minor ? guardianPerson : person;
            guardians.flush();
            enrollment.insertCharge(period.id(), member.getId(), billedTo.getId(), concept,
                    chargeDescription(concept, today));
        }
        return toResponse(member);
    }

    // ---- Reglas --------------------------------------------------------------

    private static void alreadyMember(Member member) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("id", member.getId());
        summary.put("memberNumber", member.getMemberNumber());
        summary.put("status", member.getStatus().name());
        throw new ApiException(new ApiProblem(409, "La persona ya es socia", "PERSON_ALREADY_MEMBER",
                Map.of("member", summary)));
    }

    private static ApiException duplicateNumber() {
        return new ApiException(new ApiProblem(409, "Ya existe un socio con ese número", "DUPLICATE_VALUE",
                Map.of("fields", List.of("memberNumber"))));
    }

    /** Otra persona ya tiene ese tipo y número de documento. */
    private void checkDocument(String field, Person.Data data, Person self) {
        if (data == null || data.documentNumber() == null) {
            return;
        }
        people.findByDocumentTypeAndDocumentNumber(data.documentType(), data.documentNumber())
                .filter(other -> self == null || !Objects.equals(other.getId(), self.getId()))
                .ifPresent(other -> {
                    throw duplicateDocument(field, other);
                });
    }

    private ApiException duplicateDocument(String field, Person other) {
        Map<String, Object> holder = new LinkedHashMap<>();
        holder.put("id", other.getId());
        holder.put("firstName", other.getFirstName());
        holder.put("lastName", other.getLastName());
        holder.put("member", members.findByPersonId(other.getId())
                .map(m -> {
                    Map<String, Object> member = new LinkedHashMap<>();
                    member.put("id", m.getId());
                    member.put("memberNumber", m.getMemberNumber());
                    return member;
                })
                .orElse(null));
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("fields", List.of(field));
        details.put("person", holder);
        return new ApiException(new ApiProblem(409, "Ya existe una persona con ese documento",
                "DUPLICATE_DOCUMENT", details));
    }

    private static boolean sameDocument(Person.Data a, Person.Data b) {
        return a.documentNumber() != null && a.documentType() == b.documentType()
                && a.documentNumber().equals(b.documentNumber());
    }

    /** El responsable no puede ser el propio socio y tiene que ser mayor de edad (reglas de US-9). */
    private static void checkGuardian(Person member, Person existingGuardian, Person.Data guardianData,
                                      LocalDate today) {
        if (existingGuardian != null) {
            boolean self = member != null && Objects.equals(member.getId(), existingGuardian.getId());
            if (self || isMinor(existingGuardian.getBirthDate(), today)) {
                throw new ApiException(ApiExceptionHandler.validationError(List.of("guardian.personId")));
            }
        } else if (guardianData != null && isMinor(guardianData.birthDate(), today)) {
            throw new ApiException(ApiExceptionHandler.validationError(List.of("guardian.person.birthDate")));
        }
    }

    /** Sin fecha de nacimiento no se puede saber: no se lo trata como menor. */
    private static boolean isMinor(LocalDate birthDate, LocalDate today) {
        return birthDate != null && Period.between(birthDate, today).getYears() < ADULT_AGE;
    }

    /**
     * El concepto de inscripción configurado, activo, con cuenta de ingreso
     * usable y precio vigente.
     */
    private EnrollmentConcept usableEnrollmentConcept(LocalDate today) {
        EnrollmentConcept concept = enrollment.findConcept(today).orElse(null);
        String reason = null;
        if (concept == null) {
            reason = "NOT_SET";
        } else if (!concept.active()) {
            reason = "INACTIVE";
        } else if (concept.incomeAccountId() == null) {
            reason = "NO_ACCOUNT";
        } else if (concept.amount() == null) {
            reason = "NO_PRICE";
        }
        if (reason != null) {
            throw new ApiException(new ApiProblem(409, "El concepto de inscripción no está configurado",
                    "ENROLLMENT_NOT_CONFIGURED", Map.of("reason", reason)));
        }
        return concept;
    }

    /** El período del mes actual tiene que existir y no estar generado. */
    private BillingPeriod openPeriod(LocalDate today) {
        return enrollment.findPeriod(today.getYear(), today.getMonthValue())
                .filter(BillingPeriod::isOpen)
                .orElseThrow(() -> {
                    Map<String, Object> details = new LinkedHashMap<>();
                    details.put("year", today.getYear());
                    details.put("month", today.getMonthValue());
                    return new ApiException(new ApiProblem(409,
                            "El período de facturación del mes no está abierto", "NO_OPEN_PERIOD", details));
                });
    }

    /** Nombre del concepto más el período: "Inscripción - Diciembre 2026". */
    private static String chargeDescription(EnrollmentConcept concept, LocalDate today) {
        String month = today.getMonth().getDisplayName(TextStyle.FULL_STANDALONE, SPANISH);
        String period = Character.toUpperCase(month.charAt(0)) + month.substring(1) + " " + today.getYear();
        String name = concept.name() == null ? "Inscripción" : concept.name();
        return name + " - " + period;
    }

    /** Lo que se cruzó con otra alta simultánea después de las verificaciones. */
    private static RuntimeException translate(DataIntegrityViolationException exception) {
        String message = String.valueOf(exception.getMostSpecificCause().getMessage());
        if (message.contains("ux_members_number")) {
            return duplicateNumber();
        }
        if (message.contains("ux_members_person")) {
            return new ApiException(ApiProblem.of(409, "La persona ya es socia", "PERSON_ALREADY_MEMBER"));
        }
        return exception;
    }

    private static Integer guardianPersonId(MemberRequest request) {
        return request.guardian() == null ? null : request.guardian().personId();
    }

    private static Integer familyGroupId(MemberRequest request) {
        return request.familyGroup() == null ? null : request.familyGroup().id();
    }

    private static MemberResponse toResponse(Member member) {
        Person person = member.getPerson();
        FamilyGroup group = member.getFamilyGroup();
        return new MemberResponse(
                member.getId(),
                member.getMemberNumber(),
                member.getStatus(),
                member.getJoinedOn(),
                new PersonRef(person.getId(), person.getFirstName(), person.getLastName()),
                new CategoryRef(member.getCategory().getId(), member.getCategory().getName()),
                group == null ? null : new FamilyGroupRef(group.getId(), group.getName()));
    }

    /** Hoy en Argentina: el reloj de la aplicación está en la zona del club. */
    private LocalDate today() {
        return LocalDate.now(clock);
    }

    // ---- Validación de datos ---------------------------------------------------

    /** Junta los campos faltantes o inválidos, con su ruta en el pedido ({@code person.birthDate}). */
    private static final class Validation {

        private final LocalDate today;
        private final List<String> fields = new ArrayList<>();

        Validation(LocalDate today) {
            this.today = today;
        }

        void invalid(String field) {
            if (!fields.contains(field)) {
                fields.add(field);
            }
        }

        void throwIfInvalid() {
            if (!fields.isEmpty()) {
                throw new ApiException(ApiExceptionHandler.validationError(fields));
            }
        }

        /**
         * Persona nueva: nombre, apellido, documento y fecha de nacimiento son
         * obligatorios. Un responsable además necesita mail y teléfono.
         */
        Person.Data newPerson(String prefix, PersonData data, boolean contactRequired) {
            PersonData source = data == null ? new PersonData(null, null, null, null, null, null, null, null) : data;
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
         * Persona existente: lo que trae el pedido solo completa los datos
         * vacíos. Si no tiene documento o fecha de nacimiento, hay que traerlos.
         */
        Person.Data completion(String prefix, Person existing, PersonData data) {
            PersonData source = data == null ? new PersonData(null, null, null, null, null, null, null, null) : data;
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

        String required(String field, String value, int max) {
            String clean = clean(value);
            if (clean == null || clean.length() > max) {
                invalid(field);
            }
            return clean;
        }

        String optional(String field, String value, int max) {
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
        private static String clean(String value) {
            if (value == null) {
                return null;
            }
            String trimmed = value.strip();
            return trimmed.isEmpty() ? null : trimmed;
        }
    }
}
