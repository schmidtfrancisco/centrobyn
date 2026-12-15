package ar.org.centroblancoynegro.gestion.enrollments;

import ar.org.centroblancoynegro.gestion.billableconcepts.BillableConcept;
import ar.org.centroblancoynegro.gestion.billableconcepts.BillableConceptDtos.ConceptResponse;
import ar.org.centroblancoynegro.gestion.billableconcepts.BillableConceptQueryRepository;
import ar.org.centroblancoynegro.gestion.billableconcepts.BillableConceptRepository;
import ar.org.centroblancoynegro.gestion.billableconcepts.ChargeType;
import ar.org.centroblancoynegro.gestion.disciplinegroups.CurrentGroups;
import ar.org.centroblancoynegro.gestion.disciplinegroups.DisciplineGroup;
import ar.org.centroblancoynegro.gestion.disciplinegroups.DisciplineGroupRepository;
import ar.org.centroblancoynegro.gestion.disciplines.Discipline;
import ar.org.centroblancoynegro.gestion.disciplines.DisciplineRepository;
import ar.org.centroblancoynegro.gestion.enrollments.EnrollmentDtos.ConceptReference;
import ar.org.centroblancoynegro.gestion.enrollments.EnrollmentDtos.CreateEnrollmentRequest;
import ar.org.centroblancoynegro.gestion.enrollments.EnrollmentDtos.CreatedEnrollmentResponse;
import ar.org.centroblancoynegro.gestion.enrollments.EnrollmentDtos.DisciplineReference;
import ar.org.centroblancoynegro.gestion.enrollments.EnrollmentDtos.EnrollmentWarning;
import ar.org.centroblancoynegro.gestion.enrollments.EnrollmentDtos.GroupReference;
import ar.org.centroblancoynegro.gestion.enrollments.EnrollmentDtos.MemberSummary;
import ar.org.centroblancoynegro.gestion.enrollments.EnrollmentDtos.WarningCode;
import ar.org.centroblancoynegro.gestion.enrollments.EnrollmentRepository.Period;
import ar.org.centroblancoynegro.gestion.members.Member;
import ar.org.centroblancoynegro.gestion.members.MemberRepository;
import ar.org.centroblancoynegro.gestion.members.MemberStatus;
import ar.org.centroblancoynegro.gestion.people.Person;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiExceptionHandler;
import ar.org.centroblancoynegro.gestion.web.ApiProblem;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Inscribir un socio a un grupo (US-29). La inscripción es lo que une la oferta
 * con la cobranza: la generación mensual emite un cargo por cada una vigente.
 *
 * <p>Bloquea al socio, después al grupo y su disciplina. Así, dos inscripciones
 * del mismo socio van de a una, el cupo se cuenta bien, y lo que se valida del
 * grupo y de sus conceptos (que también se cambian con el grupo bloqueado)
 * sigue valiendo al guardar.
 */
@Service
public class EnrollmentCreationService {

    private final MemberRepository members;
    private final DisciplineGroupRepository groups;
    private final DisciplineRepository disciplines;
    private final BillableConceptRepository concepts;
    private final BillableConceptQueryRepository conceptQueries;
    private final EnrollmentRepository enrollments;
    private final Clock clock;

    public EnrollmentCreationService(MemberRepository members,
                                     DisciplineGroupRepository groups,
                                     DisciplineRepository disciplines,
                                     BillableConceptRepository concepts,
                                     BillableConceptQueryRepository conceptQueries,
                                     EnrollmentRepository enrollments,
                                     Clock clock) {
        this.members = members;
        this.groups = groups;
        this.disciplines = disciplines;
        this.concepts = concepts;
        this.conceptQueries = conceptQueries;
        this.enrollments = enrollments;
        this.clock = clock;
    }

    /**
     * Se responde el primer error en este orden: datos, existencia, socio
     * inactivo, grupo inactivo, concepto, fecha futura, antes del ingreso, ya
     * inscripto y superposición. El cupo, la edad y la falta de precio solo avisan.
     */
    @Transactional
    public CreatedEnrollmentResponse create(CreateEnrollmentRequest request) {
        checkRequired(request);
        Member member = members.findByIdForUpdate(request.memberId())
                .orElseThrow(() -> new ApiException(ApiProblem.of(404, "El socio no existe", "MEMBER_NOT_FOUND")));
        DisciplineGroup group = groups.findByIdForUpdate(request.disciplineGroupId())
                .orElseThrow(() -> new ApiException(ApiProblem.of(404, "El grupo no existe", "GROUP_NOT_FOUND")));
        disciplines.findByIdForUpdate(group.getDiscipline().getId());

        if (member.getStatus() != MemberStatus.ACTIVE) {
            throw new ApiException(ApiProblem.of(409, "El socio está dado de baja: hay que reactivarlo primero",
                    "MEMBER_INACTIVE"));
        }
        CurrentGroups.check(group);
        BillableConcept concept = request.conceptId() == null ? null : findConcept(request.conceptId(), group);

        LocalDate today = LocalDate.now(clock);
        LocalDate enrolledOn = request.enrolledOn();
        checkDate(member, enrolledOn, today);
        checkPrevious(member, group, enrolledOn, today);

        long id = enrollments.insert(member.getId(), group.getId(), request.conceptId(), enrolledOn);

        List<EnrollmentWarning> warnings = new ArrayList<>();
        capacityWarning(group, today).ifPresent(warnings::add);
        ageWarning(member, group, enrolledOn).ifPresent(warnings::add);
        priceWarning(member, group, request.conceptId(), today).ifPresent(warnings::add);
        return toResponse(id, enrolledOn, member, group, concept, warnings);
    }

    // ---- Validaciones --------------------------------------------------------

    private static void checkRequired(CreateEnrollmentRequest request) {
        List<String> fields = new ArrayList<>();
        if (request.memberId() == null) {
            fields.add("memberId");
        }
        if (request.disciplineGroupId() == null) {
            fields.add("disciplineGroupId");
        }
        if (request.enrolledOn() == null) {
            fields.add("enrolledOn");
        }
        if (!fields.isEmpty()) {
            throw new ApiException(ApiExceptionHandler.validationError(fields));
        }
    }

    /** Tiene que ser una tarifa de ese grupo y seguir activa. */
    private BillableConcept findConcept(Integer conceptId, DisciplineGroup group) {
        BillableConcept concept = concepts.findById(conceptId)
                .filter(found -> found.getChargeType() == ChargeType.ACTIVITY)
                .filter(found -> found.getDisciplineGroup().getId().equals(group.getId()))
                .orElseThrow(() -> new ApiException(ApiExceptionHandler.validationError(List.of("conceptId"))));
        if (!concept.isActive()) {
            throw new ApiException(ApiProblem.of(409, "La tarifa elegida está desactivada", "CONCEPT_INACTIVE"));
        }
        return concept;
    }

    private static void checkDate(Member member, LocalDate enrolledOn, LocalDate today) {
        if (enrolledOn.isAfter(today)) {
            throw new ApiException(ApiProblem.of(400, "La fecha de inscripción no puede ser posterior a hoy",
                    "FUTURE_ENROLLMENT_DATE"));
        }
        if (enrolledOn.isBefore(member.getJoinedOn())) {
            throw new ApiException(new ApiProblem(409, "La fecha es anterior al ingreso del socio al club",
                    "BEFORE_MEMBER_JOINED", Map.of("joinedOn", member.getJoinedOn())));
        }
    }

    /** Ni dos vigentes a la vez ni una que empiece antes de que termine otra. */
    private void checkPrevious(Member member, DisciplineGroup group, LocalDate enrolledOn, LocalDate today) {
        enrollments.findActive(member.getId(), group.getId(), today).ifPresent(active -> {
            throw new ApiException(new ApiProblem(409, "El socio ya está inscripto en el grupo",
                    "ALREADY_ENROLLED", details(active)));
        });
        enrollments.findEndedOnOrAfter(member.getId(), group.getId(), enrolledOn).ifPresent(closed -> {
            throw new ApiException(new ApiProblem(409, "La fecha se superpone con una inscripción cerrada",
                    "ENROLLMENT_OVERLAP", details(closed)));
        });
    }

    /** {@code endedOn} va siempre, aunque sea nulo. */
    private static Map<String, Object> details(Period period) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("enrolledOn", period.enrolledOn());
        details.put("endedOn", period.endedOn());
        return details;
    }

    // ---- Avisos --------------------------------------------------------------

    /** Con la inscripción ya guardada: cuenta también la nueva. */
    private Optional<EnrollmentWarning> capacityWarning(DisciplineGroup group, LocalDate today) {
        if (group.getCapacity() == null) {
            return Optional.empty();
        }
        long active = enrollments.countActive(group.getId(), today);
        return active <= group.getCapacity() ? Optional.empty()
                : Optional.of(new EnrollmentWarning(WarningCode.CAPACITY_EXCEEDED,
                        Map.of("capacity", group.getCapacity(), "activeEnrollments", active)));
    }

    /** La edad a la fecha de inscripción. Sin fecha de nacimiento no se controla. */
    private static Optional<EnrollmentWarning> ageWarning(Member member, DisciplineGroup group,
                                                          LocalDate enrolledOn) {
        LocalDate birthDate = member.getPerson().getBirthDate();
        if (birthDate == null) {
            return Optional.empty();
        }
        long age = ChronoUnit.YEARS.between(birthDate, enrolledOn);
        boolean tooYoung = group.getMinAge() != null && age < group.getMinAge();
        boolean tooOld = group.getMaxAge() != null && age > group.getMaxAge();
        if (!tooYoung && !tooOld) {
            return Optional.empty();
        }
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("age", age);
        details.put("minAge", group.getMinAge());
        details.put("maxAge", group.getMaxAge());
        return Optional.of(new EnrollmentWarning(WarningCode.AGE_OUT_OF_RANGE, details));
    }

    /** Mira la tarifa elegida o, sin ella, la que le corresponde. Un precio en cero es un precio. */
    private Optional<EnrollmentWarning> priceWarning(Member member, DisciplineGroup group, Integer conceptId,
                                                     LocalDate today) {
        ConceptResponse charged = (conceptId != null
                ? conceptQueries.findById(conceptId, today)
                : conceptQueries.findApplicable(group.getId(), member.getCategory().getId(), today)).orElse(null);
        if (charged != null && charged.currentPrice() != null) {
            return Optional.empty();
        }
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("concept", charged == null ? null : new ConceptReference(charged.id(), charged.name()));
        return Optional.of(new EnrollmentWarning(WarningCode.NO_CURRENT_PRICE, details));
    }

    // ---- Respuesta -----------------------------------------------------------

    private static CreatedEnrollmentResponse toResponse(long id, LocalDate enrolledOn, Member member,
                                                        DisciplineGroup group, BillableConcept concept,
                                                        List<EnrollmentWarning> warnings) {
        Person person = member.getPerson();
        Discipline discipline = group.getDiscipline();
        return new CreatedEnrollmentResponse(
                id,
                enrolledOn,
                null,
                true,
                new MemberSummary(member.getId(), member.getMemberNumber(), person.getFirstName(),
                        person.getLastName()),
                new GroupReference(group.getId(), group.getName(),
                        new DisciplineReference(discipline.getId(), discipline.getName())),
                concept == null ? null : new ConceptReference(concept.getId(), concept.getName()),
                warnings);
    }
}
