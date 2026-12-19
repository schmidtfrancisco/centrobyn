package ar.org.centroblancoynegro.gestion.collections;

import ar.org.centroblancoynegro.gestion.collections.CollectionDtos.CollectedCharge;
import ar.org.centroblancoynegro.gestion.collections.CollectionDtos.DisciplineReference;
import ar.org.centroblancoynegro.gestion.collections.CollectionDtos.GroupCollection;
import ar.org.centroblancoynegro.gestion.collections.CollectionDtos.GroupCollectionsResponse;
import ar.org.centroblancoynegro.gestion.collections.CollectionDtos.GroupReference;
import ar.org.centroblancoynegro.gestion.collections.CollectionDtos.TeacherCollectionsResponse;
import ar.org.centroblancoynegro.gestion.collections.CollectionDtos.TeacherGroup;
import ar.org.centroblancoynegro.gestion.config.ClockConfig;
import ar.org.centroblancoynegro.gestion.disciplinegroups.DisciplineGroupDtos.DisciplineGroupResponse;
import ar.org.centroblancoynegro.gestion.disciplinegroups.DisciplineGroupService;
import ar.org.centroblancoynegro.gestion.teachers.TeacherService;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiExceptionHandler;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Lo cobrado en el mes en cada grupo, para liquidarle al profesor (US-103). No escribe nada. */
@Service
public class CollectionService {

    /** {@code AAAA-MM}. */
    private static final Pattern MONTH = Pattern.compile("\\d{4}-(0[1-9]|1[0-2])");

    private final CollectionRepository collections;
    private final TeacherService teachers;
    private final DisciplineGroupService groups;
    private final Clock clock;

    public CollectionService(CollectionRepository collections, TeacherService teachers,
                             DisciplineGroupService groups, Clock clock) {
        this.collections = collections;
        this.teachers = teachers;
        this.groups = groups;
        this.clock = clock;
    }

    /**
     * @param month    {@code AAAA-MM}; {@code null}, el mes en curso
     * @param groupIds de los que da hoy; {@code null} o vacía, todos
     */
    @Transactional(readOnly = true)
    public TeacherCollectionsResponse ofTeacher(Integer teacherId, String month, List<Integer> groupIds) {
        teachers.profile(teacherId);
        List<TeacherGroup> teacherGroups = collections.findTeacherGroups(teacherId);

        List<String> fields = new ArrayList<>();
        Optional<YearMonth> parsedMonth = parse(month);
        if (parsedMonth.isEmpty()) {
            fields.add("month");
        }
        boolean all = groupIds == null || groupIds.isEmpty();
        // Un valor vacío entre comas ("1,,2") llega como null: tampoco es un grupo suyo.
        if (!all && !teacherGroups.stream().map(TeacherGroup::id).collect(Collectors.toSet()).containsAll(groupIds)) {
            fields.add("groupIds");
        }
        if (!fields.isEmpty()) {
            throw new ApiException(ApiExceptionHandler.validationError(fields));
        }

        List<TeacherGroup> chosen = teacherGroups.stream()
                .filter(group -> all || groupIds.contains(group.id()))
                .toList();
        Map<Integer, List<CollectedCharge>> charges = collections.findCharges(
                chosen.stream().map(TeacherGroup::id).toList(), parsedMonth.orElseThrow());
        List<GroupCollection> listed = chosen.stream().map(group -> {
            List<CollectedCharge> items = charges.getOrDefault(group.id(), List.of());
            return new GroupCollection(group.reference(), group.role(), items.size(), total(items), items);
        }).toList();
        return new TeacherCollectionsResponse(parsedMonth.orElseThrow().toString(),
                listed.stream().map(GroupCollection::totalAmount).reduce(BigDecimal.ZERO, BigDecimal::add),
                teacherGroups, listed);
    }

    /** El grupo puede estar inactivo o no tener profesor: sus cobros se ven igual. */
    @Transactional(readOnly = true)
    public GroupCollectionsResponse ofGroup(Integer groupId, String month) {
        DisciplineGroupResponse group = groups.get(groupId);
        YearMonth parsedMonth = parse(month).orElseThrow(() ->
                new ApiException(ApiExceptionHandler.validationError(List.of("month"))));
        List<CollectedCharge> items = collections.findCharges(List.of(groupId), parsedMonth)
                .getOrDefault(groupId, List.of());
        return new GroupCollectionsResponse(parsedMonth.toString(),
                new GroupReference(group.id(), group.name(),
                        new DisciplineReference(group.discipline().id(), group.discipline().name())),
                collections.findGroupTeachers(groupId), items.size(), total(items), items);
    }

    /** Vacío si no es un mes; sin valor, el mes en curso en la zona del club. */
    private Optional<YearMonth> parse(String month) {
        if (month == null) {
            return Optional.of(YearMonth.now(clock.withZone(ClockConfig.CLUB_ZONE)));
        }
        return MONTH.matcher(month).matches() ? Optional.of(YearMonth.parse(month)) : Optional.empty();
    }

    private static BigDecimal total(List<CollectedCharge> items) {
        return items.stream().map(CollectedCharge::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
