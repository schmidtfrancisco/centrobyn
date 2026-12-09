package ar.org.centroblancoynegro.gestion.teachers;

import ar.org.centroblancoynegro.gestion.teachers.TeacherDtos.TeacherGroup;
import ar.org.centroblancoynegro.gestion.teachers.TeacherDtos.TeacherListItem;
import ar.org.centroblancoynegro.gestion.teachers.TeacherDtos.TeacherProfileResponse;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiProblem;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Collator;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Listado de profesores con los grupos que dictan hoy (US-28) y ficha de cada uno (US-26). */
@Service
public class TeacherService {

    /**
     * Orden alfabético sin distinguir mayúsculas ni tildes: "Ruiz" y "ruiz" son el
     * mismo apellido, y entre ellos decide el nombre.
     */
    private static final Collator COLLATOR = Collator.getInstance(Locale.forLanguageTag("es-AR"));

    static {
        COLLATOR.setStrength(Collator.PRIMARY);
    }

    private static final Comparator<TeacherListItem> BY_LAST_AND_FIRST_NAME = Comparator
            .comparing(TeacherListItem::lastName, COLLATOR)
            .thenComparing(TeacherListItem::firstName, COLLATOR)
            .thenComparing(TeacherListItem::id);

    /** Primero donde es titular; dentro de cada rol, por disciplina y nombre del grupo. */
    private static final Comparator<TeacherGroup> BY_ROLE_DISCIPLINE_AND_NAME = Comparator
            .comparing(TeacherGroup::role)
            .thenComparing(group -> group.discipline().name(), COLLATOR)
            .thenComparing(group -> group.discipline().id())
            .thenComparing(TeacherGroup::name, COLLATOR)
            .thenComparing(TeacherGroup::id);

    private final TeacherQueryRepository queries;

    public TeacherService(TeacherQueryRepository queries) {
        this.queries = queries;
    }

    /**
     * @param search          partes del nombre o el apellido; {@code null} o vacío, todos
     * @param disciplineId    solo los que tienen un grupo vigente de esa disciplina; {@code null}, todos
     * @param includeInactive suma los profesores inactivos
     */
    @Transactional(readOnly = true)
    public List<TeacherListItem> find(String search, Integer disciplineId, boolean includeInactive) {
        return queries.find(search, disciplineId, includeInactive).stream()
                .map(TeacherService::withSortedGroups)
                .sorted(BY_LAST_AND_FIRST_NAME)
                .toList();
    }

    @Transactional(readOnly = true)
    public TeacherProfileResponse profile(Integer id) {
        return queries.findProfile(id).orElseThrow(() -> new ApiException(
                ApiProblem.of(404, "El profesor no existe", "TEACHER_NOT_FOUND")));
    }

    private static TeacherListItem withSortedGroups(TeacherListItem teacher) {
        return new TeacherListItem(teacher.id(), teacher.firstName(), teacher.lastName(), teacher.phone(),
                teacher.isActive(), teacher.groups().stream().sorted(BY_ROLE_DISCIPLINE_AND_NAME).toList());
    }
}
