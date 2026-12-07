package ar.org.centroblancoynegro.gestion.disciplinegroups;

import ar.org.centroblancoynegro.gestion.disciplinegroups.DisciplineGroupDtos.DisciplineGroupListItem;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Collator;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Listado de grupos de disciplinas (US-35). */
@Service
public class DisciplineGroupService {

    /** El mismo orden alfabético que el catálogo de disciplinas. */
    private static final Collator COLLATOR = Collator.getInstance(Locale.forLanguageTag("es-AR"));

    /** Por disciplina y, dentro de cada una, por nombre. El id desempata para no mezclar disciplinas. */
    private static final Comparator<DisciplineGroupListItem> BY_DISCIPLINE_AND_NAME = Comparator
            .comparing((DisciplineGroupListItem group) -> group.discipline().name(), COLLATOR)
            .thenComparing(group -> group.discipline().id())
            .thenComparing(DisciplineGroupListItem::name, COLLATOR)
            .thenComparing(DisciplineGroupListItem::id);

    private final DisciplineGroupQueryRepository groups;
    private final Clock clock;

    public DisciplineGroupService(DisciplineGroupQueryRepository groups, Clock clock) {
        this.groups = groups;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<DisciplineGroupListItem> find(DisciplineGroupFilter filter) {
        return groups.find(filter, LocalDate.now(clock)).stream().sorted(BY_DISCIPLINE_AND_NAME).toList();
    }
}
