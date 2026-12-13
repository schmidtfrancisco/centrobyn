package ar.org.centroblancoynegro.gestion.members;

import ar.org.centroblancoynegro.gestion.members.GuardianDtos.CompleteData;
import ar.org.centroblancoynegro.gestion.members.GuardianDtos.GuardedMember;
import ar.org.centroblancoynegro.gestion.members.GuardianDtos.GuardianResponse;
import ar.org.centroblancoynegro.gestion.members.GuardianDtos.LinkGuardianRequest;
import ar.org.centroblancoynegro.gestion.members.GuardianDtos.UpdateGuardianRequest;
import ar.org.centroblancoynegro.gestion.members.MemberDtos.ProfilePerson;
import ar.org.centroblancoynegro.gestion.people.Person;
import ar.org.centroblancoynegro.gestion.people.PersonRepository;
import ar.org.centroblancoynegro.gestion.people.PersonValidation;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiExceptionHandler;
import ar.org.centroblancoynegro.gestion.web.ApiProblem;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Responsables de un socio menor (US-9): vincular, editar, pasar a primario y
 * desvincular. Un socio dado de baja se administra igual; uno mayor de edad,
 * no. Cada operación bloquea al socio, así dos cambios simultáneos sobre sus
 * responsables no lo dejan sin ninguno ni con dos primarios.
 *
 * <p>Desvincular borra la fila del vínculo, nunca la persona. Cambiar el
 * primario no toca los cargos ya emitidos: guardan a quién se le emitieron.
 */
@Service
public class GuardianService {

    private static final CompleteData NOTHING_TO_COMPLETE = new CompleteData(null, null, null);

    private final MemberRepository members;
    private final MemberGuardianRepository guardians;
    private final PersonRepository people;
    private final GuardianQueryRepository queries;
    private final Clock clock;

    public GuardianService(MemberRepository members, MemberGuardianRepository guardians, PersonRepository people,
                           GuardianQueryRepository queries, Clock clock) {
        this.members = members;
        this.guardians = guardians;
        this.people = people;
        this.queries = queries;
        this.clock = clock;
    }

    /** Los responsables del socio, menor o no: primero el primario. */
    @Transactional(readOnly = true)
    public List<GuardianResponse> list(Integer memberId) {
        if (!members.existsById(memberId)) {
            throw memberNotFound();
        }
        return toResponses(guardians.findByMemberIdWithPerson(memberId));
    }

    /**
     * Verifica todo antes de escribir, en este orden: socio menor, datos
     * faltantes o inválidos, el propio socio, ya vinculado, documento repetido,
     * responsable menor y, al crear, mail repetido. Si el socio no tiene
     * primario, el nuevo pasa a serlo.
     */
    @Transactional
    public GuardianResponse link(Integer memberId, LinkGuardianRequest request) {
        Member member = lockMember(memberId);
        LocalDate today = today();
        requireMinor(member, today);

        PersonValidation validation = new PersonValidation(today);
        Person existing = null;
        Person.Data completion = null;
        Person.Data newPerson = null;
        if ((request.personId() == null) == (request.person() == null)) {
            validation.invalid("personId");
            validation.invalid("person");
        } else if (request.personId() != null) {
            existing = people.findById(request.personId()).orElse(null);
            if (existing == null) {
                validation.invalid("personId");
            } else {
                CompleteData complete = request.complete() == null ? NOTHING_TO_COMPLETE : request.complete();
                completion = validation.guardianCompletion("complete", existing, complete.birthDate(),
                        complete.email(), complete.phone());
            }
        } else {
            newPerson = validation.guardian("person", request.person());
        }
        String relationship = validation.optional("relationship", request.relationship(),
                MemberGuardian.RELATIONSHIP_MAX);
        validation.throwIfInvalid();

        if (existing != null) {
            if (Objects.equals(existing.getId(), member.getPerson().getId())) {
                throw new ApiException(ApiProblem.of(409, "El socio no puede ser su propio responsable",
                        "GUARDIAN_IS_MEMBER"));
            }
            if (guardians.existsByMemberIdAndGuardianId(memberId, existing.getId())) {
                throw alreadyGuardian();
            }
            LocalDate birthDate = existing.getBirthDate() != null ? existing.getBirthDate() : completion.birthDate();
            if (MemberRegistrationService.isMinor(birthDate, today)) {
                throw underage("complete.birthDate");
            }
        } else {
            checkDocument(newPerson, null);
            if (MemberRegistrationService.isMinor(newPerson.birthDate(), today)) {
                throw underage("person.birthDate");
            }
            if (!Boolean.TRUE.equals(request.allowDuplicateEmail())) {
                people.findFirstByEmailIgnoreCaseOrderByIdAsc(newPerson.email()).ifPresent(other -> {
                    throw possibleDuplicateEmail(other);
                });
            }
        }

        boolean hasPrimary = guardians.findByMemberIdWithPerson(memberId).stream()
                .anyMatch(MemberGuardian::isPrimary);
        try {
            Person person;
            if (existing != null) {
                existing.completeWith(completion);
                person = existing;
            } else {
                person = people.save(new Person(newPerson));
            }
            MemberGuardian link = guardians.saveAndFlush(
                    MemberGuardian.link(member, person, relationship, !hasPrimary));
            return toResponses(List.of(link)).getFirst();
        } catch (DataIntegrityViolationException exception) {
            throw translate(exception);
        }
    }

    /**
     * Corrige los datos de la persona, incluidos el nombre y el documento, que
     * cambian en todos sus roles, y la relación con este socio.
     */
    @Transactional
    public GuardianResponse update(Integer memberId, Integer id, UpdateGuardianRequest request) {
        Member member = lockMember(memberId);
        MemberGuardian link = findLink(memberId, id);
        LocalDate today = today();
        requireMinor(member, today);

        PersonValidation validation = new PersonValidation(today);
        Person.Data data = validation.guardian("person", request.person());
        String relationship = validation.optional("relationship", request.relationship(),
                MemberGuardian.RELATIONSHIP_MAX);
        validation.throwIfInvalid();

        checkDocument(data, link.getGuardian());
        if (MemberRegistrationService.isMinor(data.birthDate(), today)) {
            throw underage("person.birthDate");
        }

        link.getGuardian().correctWith(data);
        link.setRelationship(relationship);
        try {
            guardians.flush();
        } catch (DataIntegrityViolationException exception) {
            throw translate(exception);
        }
        return toResponses(List.of(link)).getFirst();
    }

    /** El anterior primario deja de serlo. Los cargos ya emitidos siguen a su nombre. */
    @Transactional
    public List<GuardianResponse> makePrimary(Integer memberId, Integer id) {
        Member member = lockMember(memberId);
        MemberGuardian link = findLink(memberId, id);
        requireMinor(member, today());

        if (!link.isPrimary()) {
            // Primero se desmarca al anterior: el índice único admite un solo primario por socio.
            guardians.findByMemberIdWithPerson(memberId).stream()
                    .filter(MemberGuardian::isPrimary)
                    .forEach(previous -> previous.setPrimary(false));
            guardians.flush();
            link.setPrimary(true);
            guardians.flush();
        }
        return toResponses(guardians.findByMemberIdWithPerson(memberId));
    }

    /**
     * Borra el vínculo; la persona sigue registrada. No se quita al único
     * responsable, y al quitar al primario hay que elegir quién pasa a serlo.
     */
    @Transactional
    public void unlink(Integer memberId, Integer id, Integer newPrimaryId) {
        Member member = lockMember(memberId);
        MemberGuardian link = findLink(memberId, id);
        requireMinor(member, today());

        List<MemberGuardian> all = guardians.findByMemberIdWithPerson(memberId);
        if (all.size() <= 1) {
            throw new ApiException(ApiProblem.of(409, "El socio tiene que tener al menos un responsable",
                    "LAST_GUARDIAN"));
        }
        MemberGuardian newPrimary = null;
        if (link.isPrimary()) {
            newPrimary = all.stream()
                    .filter(other -> !Objects.equals(other.getId(), id))
                    .filter(other -> Objects.equals(other.getId(), newPrimaryId))
                    .findFirst()
                    .orElseThrow(() -> new ApiException(ApiExceptionHandler.validationError(
                            List.of("newPrimaryId"))));
        }

        guardians.delete(link);
        guardians.flush();
        if (newPrimary != null) {
            newPrimary.setPrimary(true);
            guardians.flush();
        }
    }

    // ---- Reglas --------------------------------------------------------------

    private Member lockMember(Integer memberId) {
        return members.findByIdForUpdate(memberId).orElseThrow(GuardianService::memberNotFound);
    }

    private MemberGuardian findLink(Integer memberId, Integer id) {
        return guardians.findByIdAndMemberId(id, memberId).orElseThrow(() -> new ApiException(
                ApiProblem.of(404, "El responsable no existe", "GUARDIAN_NOT_FOUND")));
    }

    /** Hoy en Argentina, según la fecha de nacimiento: un socio dado de baja también cuenta. */
    private static void requireMinor(Member member, LocalDate today) {
        if (!MemberRegistrationService.isMinor(member.getPerson().getBirthDate(), today)) {
            throw new ApiException(ApiProblem.of(409, "El socio no es menor de edad", "MEMBER_NOT_MINOR"));
        }
    }

    /** Otra persona ya tiene ese tipo y número de documento. */
    private void checkDocument(Person.Data data, Person self) {
        if (data.documentNumber() == null) {
            return;
        }
        people.findByDocumentTypeAndDocumentNumber(data.documentType(), data.documentNumber())
                .filter(other -> self == null || !Objects.equals(other.getId(), self.getId()))
                .ifPresent(other -> {
                    Map<String, Object> holder = new LinkedHashMap<>();
                    holder.put("id", other.getId());
                    holder.put("firstName", other.getFirstName());
                    holder.put("lastName", other.getLastName());
                    throw duplicateDocument(holder);
                });
    }

    private static ApiException duplicateDocument(Map<String, Object> holder) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("fields", List.of("person.documentNumber"));
        if (holder != null) {
            details.put("person", holder);
        }
        return new ApiException(new ApiProblem(409, "Ya existe una persona con ese documento",
                "DUPLICATE_DOCUMENT", details));
    }

    private static ApiException possibleDuplicateEmail(Person other) {
        Map<String, Object> holder = new LinkedHashMap<>();
        holder.put("id", other.getId());
        holder.put("firstName", other.getFirstName());
        holder.put("lastName", other.getLastName());
        holder.put("documentType", other.getDocumentType() == null ? null : other.getDocumentType().name());
        holder.put("documentNumber", other.getDocumentNumber());
        return new ApiException(new ApiProblem(409, "Ya hay una persona con ese email",
                "POSSIBLE_DUPLICATE_EMAIL", Map.of("person", holder)));
    }

    private static ApiException underage(String field) {
        return new ApiException(new ApiProblem(400, "El responsable tiene que ser mayor de edad",
                "GUARDIAN_UNDERAGE", Map.of("fields", List.of(field))));
    }

    private static ApiException alreadyGuardian() {
        return new ApiException(ApiProblem.of(409, "La persona ya es responsable del socio", "ALREADY_GUARDIAN"));
    }

    private static ApiException memberNotFound() {
        return new ApiException(ApiProblem.of(404, "El socio no existe", "MEMBER_NOT_FOUND"));
    }

    /**
     * Lo que se cruzó con otra operación simultánea después de las
     * verificaciones. La transacción ya no admite consultas: el error sale sin
     * los datos del otro.
     */
    private static RuntimeException translate(DataIntegrityViolationException exception) {
        String message = String.valueOf(exception.getMostSpecificCause().getMessage());
        if (message.contains("ux_mg_member_guardian")) {
            return alreadyGuardian();
        }
        if (message.contains("ux_people_document")) {
            return duplicateDocument(null);
        }
        return exception;
    }

    private List<GuardianResponse> toResponses(List<MemberGuardian> links) {
        List<Integer> personIds = links.stream().map(link -> link.getGuardian().getId()).distinct().toList();
        Map<Integer, List<GuardianRole>> roles = queries.otherRoles(personIds);
        Map<Integer, List<GuardedMember>> guarded = queries.guardianOf(personIds);
        return links.stream().map(link -> {
            Person person = link.getGuardian();
            return new GuardianResponse(
                    link.getId(),
                    link.getRelationship(),
                    link.isPrimary(),
                    new ProfilePerson(person.getId(), person.getFirstName(), person.getLastName(),
                            person.getDocumentType(), person.getDocumentNumber(), person.getBirthDate(),
                            person.getEmail(), person.getPhone(), person.getAddress()),
                    roles.getOrDefault(person.getId(), List.of()),
                    guarded.getOrDefault(person.getId(), List.of()));
        }).toList();
    }

    /** Hoy en Argentina: el reloj de la aplicación está en la zona del club. */
    private LocalDate today() {
        return LocalDate.now(clock);
    }
}
