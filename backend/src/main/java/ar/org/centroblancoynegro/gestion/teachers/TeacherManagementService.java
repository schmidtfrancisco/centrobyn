package ar.org.centroblancoynegro.gestion.teachers;

import ar.org.centroblancoynegro.gestion.people.Person;
import ar.org.centroblancoynegro.gestion.people.PersonRepository;
import ar.org.centroblancoynegro.gestion.people.PersonValidation;
import ar.org.centroblancoynegro.gestion.teachers.TeacherDtos.ActiveGroup;
import ar.org.centroblancoynegro.gestion.teachers.TeacherDtos.CreateTeacherRequest;
import ar.org.centroblancoynegro.gestion.teachers.TeacherDtos.TeacherProfileResponse;
import ar.org.centroblancoynegro.gestion.teachers.TeacherDtos.UpdateTeacherRequest;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiProblem;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Administración de profesores (US-25): alta, edición, desactivación y
 * reactivación. El profesor es un rol sobre la persona: el alta puede crear la
 * persona en la misma operación, la edición corrige sus datos para todos sus
 * roles, y desactivar al profesor no toca ni a la persona ni a sus grupos.
 * Nada se borra.
 */
@Service
public class TeacherManagementService {

    /** Primero donde es titular; dentro de cada rol, por disciplina y nombre del grupo. */
    private static final Comparator<ActiveGroup> BY_ROLE_DISCIPLINE_AND_NAME = Comparator
            .comparing(ActiveGroup::role)
            .thenComparing(group -> group.discipline().name(), TeacherService.COLLATOR)
            .thenComparing(group -> group.discipline().id())
            .thenComparing(ActiveGroup::name, TeacherService.COLLATOR)
            .thenComparing(ActiveGroup::id);

    private final TeacherRepository teachers;
    private final PersonRepository people;
    private final TeacherQueryRepository queries;
    private final Clock clock;

    public TeacherManagementService(TeacherRepository teachers, PersonRepository people,
                                    TeacherQueryRepository queries, Clock clock) {
        this.teachers = teachers;
        this.people = people;
        this.queries = queries;
        this.clock = clock;
    }

    /**
     * Verifica todo antes de escribir, en este orden: datos faltantes o
     * inválidos, fecha de ingreso futura, persona ya profesor y documento
     * repetido. Una persona existente no se modifica.
     */
    @Transactional
    public TeacherProfileResponse create(CreateTeacherRequest request) {
        LocalDate today = LocalDate.now(clock);
        PersonValidation validation = new PersonValidation(today);
        Person existing = null;
        Person.Data personData = null;
        if ((request.personId() == null) == (request.person() == null)) {
            validation.invalid("personId");
            validation.invalid("person");
        } else if (request.personId() != null) {
            existing = people.findById(request.personId()).orElse(null);
            if (existing == null) {
                validation.invalid("personId");
            }
        } else {
            personData = validation.person("person", request.person(), false);
        }
        String notes = PersonValidation.clean(request.notes());
        validation.throwIfInvalid();

        checkHireDate(request.hiredOn(), today);
        if (existing != null) {
            teachers.findByPersonId(existing.getId()).ifPresent(teacher -> {
                throw alreadyTeacher(teacher);
            });
        } else {
            checkDocument(personData, null);
        }

        try {
            Person person = existing != null ? existing : people.save(new Person(personData));
            Teacher teacher = teachers.saveAndFlush(new Teacher(person, request.hiredOn(), notes));
            return profile(teacher.getId());
        } catch (DataIntegrityViolationException exception) {
            throw translate(exception);
        }
    }

    /**
     * Corrige los datos de la persona, incluidos el nombre y el documento, y
     * los del profesor. Activo o inactivo, se puede editar.
     */
    @Transactional
    public TeacherProfileResponse update(Integer id, UpdateTeacherRequest request) {
        Teacher teacher = lock(id);
        LocalDate today = LocalDate.now(clock);
        PersonValidation validation = new PersonValidation(today);
        Person.Data personData = validation.person("person", request.person(), false);
        String notes = PersonValidation.clean(request.notes());
        validation.throwIfInvalid();

        checkHireDate(request.hiredOn(), today);
        checkDocument(personData, teacher.getPerson());

        teacher.getPerson().correctWith(personData);
        teacher.update(request.hiredOn(), notes);
        try {
            teachers.flush();
        } catch (DataIntegrityViolationException exception) {
            throw translate(exception);
        }
        return profile(id);
    }

    /**
     * Solo si no está en ningún grupo vigente. Sus asignaciones a grupos
     * inactivos quedan como estaban, y la persona y sus otros roles, también.
     */
    @Transactional
    public TeacherProfileResponse deactivate(Integer id) {
        Teacher teacher = lock(id);
        if (teacher.isActive()) {
            List<ActiveGroup> groups = queries.findActiveGroups(id).stream()
                    .sorted(BY_ROLE_DISCIPLINE_AND_NAME)
                    .toList();
            if (!groups.isEmpty()) {
                throw new ApiException(new ApiProblem(409, "El profesor está asignado a grupos activos",
                        "TEACHER_HAS_ACTIVE_GROUPS", Map.of("groups", groups)));
            }
            teacher.setActive(false);
            teachers.flush();
        }
        return profile(id);
    }

    /** Vuelve a estar activo con las asignaciones que tenía. */
    @Transactional
    public TeacherProfileResponse reactivate(Integer id) {
        Teacher teacher = lock(id);
        if (!teacher.isActive()) {
            teacher.setActive(true);
            teachers.flush();
        }
        return profile(id);
    }

    // ---- Reglas --------------------------------------------------------------

    private Teacher lock(Integer id) {
        return teachers.findByIdForUpdate(id).orElseThrow(TeacherManagementService::notFound);
    }

    private TeacherProfileResponse profile(Integer id) {
        return queries.findProfile(id).orElseThrow(TeacherManagementService::notFound);
    }

    /** Hoy en la zona del club o antes; sin fecha, se acepta. */
    private static void checkHireDate(LocalDate hiredOn, LocalDate today) {
        if (hiredOn != null && hiredOn.isAfter(today)) {
            throw new ApiException(ApiProblem.of(400, "La fecha de ingreso no puede ser posterior a hoy",
                    "FUTURE_HIRE_DATE"));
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

    private static ApiException alreadyTeacher(Teacher teacher) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("id", teacher.getId());
        summary.put("isActive", teacher.isActive());
        return new ApiException(new ApiProblem(409, "La persona ya es profesor", "PERSON_ALREADY_TEACHER",
                Map.of("teacher", summary)));
    }

    private static ApiException notFound() {
        return new ApiException(ApiProblem.of(404, "El profesor no existe", "TEACHER_NOT_FOUND"));
    }

    /**
     * Lo que se cruzó con otra operación simultánea después de las
     * verificaciones. La transacción ya no admite consultas: el error sale sin
     * los datos del otro.
     */
    private static RuntimeException translate(DataIntegrityViolationException exception) {
        String message = String.valueOf(exception.getMostSpecificCause().getMessage());
        if (message.contains("ux_teachers_person")) {
            return new ApiException(ApiProblem.of(409, "La persona ya es profesor", "PERSON_ALREADY_TEACHER"));
        }
        if (message.contains("ux_people_document")) {
            return duplicateDocument(null);
        }
        if (message.contains("ck_teachers_hired")) {
            return new ApiException(ApiProblem.of(400, "La fecha de ingreso no puede ser posterior a hoy",
                    "FUTURE_HIRE_DATE"));
        }
        return exception;
    }
}
