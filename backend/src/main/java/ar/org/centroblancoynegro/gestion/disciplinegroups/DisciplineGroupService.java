package ar.org.centroblancoynegro.gestion.disciplinegroups;

import ar.org.centroblancoynegro.gestion.accounts.Account;
import ar.org.centroblancoynegro.gestion.accounts.AccountRepository;
import ar.org.centroblancoynegro.gestion.accounts.IncomeAccounts;
import ar.org.centroblancoynegro.gestion.clubsettings.ClubSettingsRepository;
import ar.org.centroblancoynegro.gestion.clubsettings.ClubSettingsRepository.Category;
import ar.org.centroblancoynegro.gestion.disciplinegroups.DisciplineGroupDtos.CreateDisciplineGroupRequest;
import ar.org.centroblancoynegro.gestion.disciplinegroups.DisciplineGroupDtos.DisciplineGroupListItem;
import ar.org.centroblancoynegro.gestion.disciplinegroups.DisciplineGroupDtos.DisciplineGroupResponse;
import ar.org.centroblancoynegro.gestion.disciplinegroups.DisciplineGroupDtos.UpdateDisciplineGroupRequest;
import ar.org.centroblancoynegro.gestion.disciplines.Discipline;
import ar.org.centroblancoynegro.gestion.disciplines.DisciplineRepository;
import ar.org.centroblancoynegro.gestion.enrollments.EnrollmentRepository;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiExceptionHandler;
import ar.org.centroblancoynegro.gestion.web.ApiProblem;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.text.Collator;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Grupos de disciplinas: listado (US-35), alta y edición (US-19).
 *
 * <p>El alta crea el grupo con sus meses de cobro y sus conceptos: todo o nada.
 * La edición no toca los meses, los conceptos ni los precios, y tampoco los
 * cargos ya emitidos, que guardan su propia descripción y cuenta.
 */
@Service
public class DisciplineGroupService {

    private static final int NAME_MAX = 60;
    private static final int AGE_MIN = 0;
    private static final int AGE_MAX = 120;
    /** La columna es {@code smallint}. */
    private static final int CAPACITY_MAX = Short.MAX_VALUE;
    /** Lo que entra en {@code decimal(12,2)}. */
    private static final BigDecimal PRICE_MAX = new BigDecimal("9999999999.99");
    private static final int PRICE_DECIMALS = 2;
    private static final int LAST_MONTH = 12;

    /** El mismo orden alfabético que el catálogo de disciplinas. */
    private static final Collator COLLATOR = Collator.getInstance(Locale.forLanguageTag("es-AR"));

    /** Por disciplina y, dentro de cada una, por nombre. El id desempata para no mezclar disciplinas. */
    private static final Comparator<DisciplineGroupListItem> BY_DISCIPLINE_AND_NAME = Comparator
            .comparing((DisciplineGroupListItem group) -> group.discipline().name(), COLLATOR)
            .thenComparing(group -> group.discipline().id())
            .thenComparing(DisciplineGroupListItem::name, COLLATOR)
            .thenComparing(DisciplineGroupListItem::id);

    private final DisciplineGroupQueryRepository queries;
    private final DisciplineGroupRepository groups;
    private final GroupBillingRepository billing;
    private final DisciplineRepository disciplines;
    private final AccountRepository accounts;
    private final ClubSettingsRepository settings;
    private final EnrollmentRepository enrollments;
    private final Clock clock;

    public DisciplineGroupService(DisciplineGroupQueryRepository queries,
                                  DisciplineGroupRepository groups,
                                  GroupBillingRepository billing,
                                  DisciplineRepository disciplines,
                                  AccountRepository accounts,
                                  ClubSettingsRepository settings,
                                  EnrollmentRepository enrollments,
                                  Clock clock) {
        this.queries = queries;
        this.groups = groups;
        this.billing = billing;
        this.disciplines = disciplines;
        this.accounts = accounts;
        this.settings = settings;
        this.enrollments = enrollments;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<DisciplineGroupListItem> find(DisciplineGroupFilter filter) {
        return queries.find(filter, today()).stream().sorted(BY_DISCIPLINE_AND_NAME).toList();
    }

    @Transactional(readOnly = true)
    public DisciplineGroupResponse get(Integer id) {
        return findResponse(id);
    }

    /**
     * En este orden: datos faltantes o inválidos, rango de edad, disciplina
     * activa, nombre repetido, cuenta de ingresos y categoría de socio pleno.
     *
     * <p>La disciplina queda bloqueada hasta terminar: no se puede desactivar en
     * el medio, y dos altas a la vez no pueden repetir el nombre.
     */
    @Transactional
    public DisciplineGroupResponse create(CreateDisciplineGroupRequest request) {
        Discipline discipline = request.disciplineId() == null ? null
                : disciplines.findByIdForUpdate(request.disciplineId()).orElse(null);

        List<String> fields = new ArrayList<>();
        if (discipline == null) {
            fields.add("disciplineId");
        }
        DisciplineGroup.Data data = readData(request.name(), request.minAge(), request.maxAge(), request.gender(),
                request.capacity(), request.incomeAccountId(), fields);
        if (!isValidPrice(request.price())) {
            fields.add("price");
        }
        if (!areValidMonths(request.billingMonths())) {
            fields.add("billingMonths");
        }
        rejectInvalid(fields);
        checkAgeRange(data);

        if (!discipline.isActive()) {
            throw new ApiException(ApiProblem.of(409, "La disciplina está desactivada", "DISCIPLINE_INACTIVE"));
        }
        checkUniqueName(discipline.getId(), data.name(), null);
        checkAccount(data);
        Integer fullMemberCategoryId = requireFullMemberCategory();

        Integer id = groups.saveAndFlush(new DisciplineGroup(discipline, data)).getId();
        billing.createMonths(id, request.billingMonths());
        billing.createConcepts(id, fullMemberCategoryId, request.price(), today());
        return findResponse(id);
    }

    /**
     * Las mismas validaciones que el alta, salvo la disciplina y la categoría de
     * socio pleno, que se controlan solo al crear. Un cupo menor que los
     * inscriptos se acepta: la respuesta trae los dos números.
     */
    @Transactional
    public DisciplineGroupResponse update(Integer id, UpdateDisciplineGroupRequest request) {
        DisciplineGroup group = groups.findByIdForUpdate(id).orElseThrow(DisciplineGroupService::notFound);

        List<String> fields = new ArrayList<>();
        DisciplineGroup.Data data = readData(request.name(), request.minAge(), request.maxAge(), request.gender(),
                request.capacity(), request.incomeAccountId(), fields);
        rejectInvalid(fields);
        checkAgeRange(data);

        // Bloqueada, para que otro grupo no tome el mismo nombre a la vez.
        Integer disciplineId = group.getDiscipline().getId();
        disciplines.findByIdForUpdate(disciplineId);
        checkUniqueName(disciplineId, data.name(), id);
        checkAccount(data);

        group.update(data);
        groups.flush();
        return findResponse(id);
    }

    @Transactional
    public DisciplineGroupResponse deactivate(Integer id) {
        // El alta de una inscripción toma este mismo bloqueo antes de validar el grupo.
        DisciplineGroup group = groups.findByIdForUpdate(id).orElseThrow(DisciplineGroupService::notFound);
        if (!group.isActive()) {
            throw new ApiException(ApiProblem.of(409, "El grupo ya está desactivado", "GROUP_ALREADY_INACTIVE"));
        }
        LocalDate today = today();
        long activeEnrollments = enrollments.countActive(id, today);
        if (activeEnrollments > 0) {
            throw new ApiException(new ApiProblem(409, "El grupo tiene inscripciones activas",
                    "GROUP_HAS_ACTIVE_ENROLLMENTS", Map.of("activeEnrollments", activeEnrollments)));
        }
        group.deactivate();
        groups.flush();
        return findResponse(id, today);
    }

    @Transactional
    public DisciplineGroupResponse reactivate(Integer id) {
        DisciplineGroup group = groups.findByIdForUpdate(id).orElseThrow(DisciplineGroupService::notFound);
        if (group.isActive()) {
            throw new ApiException(ApiProblem.of(409, "El grupo ya está activo", "GROUP_ALREADY_ACTIVE"));
        }
        Discipline discipline = disciplines.findByIdForUpdate(group.getDiscipline().getId()).orElseThrow();
        if (!discipline.isActive()) {
            throw new ApiException(ApiProblem.of(409, "La disciplina está desactivada", "DISCIPLINE_INACTIVE"));
        }
        group.reactivate();
        groups.flush();
        return findResponse(id);
    }

    // ---- Validaciones --------------------------------------------------------

    /** Los datos que comparten el alta y la edición; los inválidos se agregan a {@code fields}. */
    private DisciplineGroup.Data readData(String rawName, Integer minAge, Integer maxAge, GroupGender gender,
                                          Integer capacity, Integer accountId, List<String> fields) {
        String name = rawName == null ? "" : rawName.strip();
        if (name.isEmpty() || name.length() > NAME_MAX) {
            fields.add("name");
        }
        if (!isValidAge(minAge)) {
            fields.add("minAge");
        }
        if (!isValidAge(maxAge)) {
            fields.add("maxAge");
        }
        // Vacío es sin límite; cero no vale.
        if (capacity != null && (capacity <= 0 || capacity > CAPACITY_MAX)) {
            fields.add("capacity");
        }
        Account account = accountId == null ? null : accounts.findById(accountId).orElse(null);
        if (accountId != null && account == null) {
            fields.add("incomeAccountId");
        }
        return new DisciplineGroup.Data(name, minAge, maxAge, gender, capacity, account);
    }

    private static void rejectInvalid(List<String> fields) {
        if (!fields.isEmpty()) {
            throw new ApiException(ApiExceptionHandler.validationError(fields));
        }
    }

    private static boolean isValidAge(Integer age) {
        return age == null || (age >= AGE_MIN && age <= AGE_MAX);
    }

    /** Vacío es «sin precio» y cero es «sin arancel»: los dos valen. */
    private static boolean isValidPrice(BigDecimal price) {
        return price == null || (price.signum() >= 0 && price.compareTo(PRICE_MAX) <= 0
                && price.stripTrailingZeros().scale() <= PRICE_DECIMALS);
    }

    private static boolean areValidMonths(List<Integer> months) {
        return months != null && !months.isEmpty()
                && months.stream().allMatch(month -> month != null && month >= 1 && month <= LAST_MONTH)
                && new HashSet<>(months).size() == months.size();
    }

    private static void checkAgeRange(DisciplineGroup.Data data) {
        if (data.minAge() != null && data.maxAge() != null && data.minAge() > data.maxAge()) {
            throw new ApiException(ApiProblem.of(400,
                    "La edad mínima no puede ser mayor que la máxima", "INVALID_AGE_RANGE"));
        }
    }

    /** Único entre los grupos de la disciplina, activos o inactivos, sin distinguir mayúsculas. */
    private void checkUniqueName(Integer disciplineId, String name, Integer ownId) {
        boolean repeated = groups.findByDisciplineIdAndNameIgnoreCase(disciplineId, name).stream()
                .anyMatch(other -> !Objects.equals(other.getId(), ownId));
        if (repeated) {
            throw new ApiException(new ApiProblem(409, "Ya existe un grupo con ese nombre en la disciplina",
                    "DUPLICATE_VALUE", Map.of("fields", List.of("name"))));
        }
    }

    private static void checkAccount(DisciplineGroup.Data data) {
        if (data.incomeAccount() != null) {
            IncomeAccounts.check(data.incomeAccount());
        }
    }

    /**
     * La categoría configurada como pleno, que tiene que estar activa. La
     * configuración no puede cambiar hasta que el grupo quede creado: con
     * grupos, esa categoría ya no se cambia.
     */
    private Integer requireFullMemberCategory() {
        Integer categoryId = settings.findForShare().fullMemberCategoryId();
        if (categoryId == null) {
            throw fullMemberCategoryProblem("Falta configurar la categoría de socio pleno", "NOT_SET");
        }
        if (!settings.findCategory(categoryId).map(Category::active).orElse(false)) {
            throw fullMemberCategoryProblem("La categoría de socio pleno está desactivada", "INACTIVE");
        }
        return categoryId;
    }

    private static ApiException fullMemberCategoryProblem(String title, String reason) {
        return new ApiException(new ApiProblem(409, title, "FULL_MEMBER_CATEGORY_NOT_CONFIGURED",
                Map.of("reason", reason)));
    }

    // ---- Respuesta -----------------------------------------------------------

    private DisciplineGroupResponse findResponse(Integer id) {
        return findResponse(id, today());
    }

    private DisciplineGroupResponse findResponse(Integer id, LocalDate date) {
        return queries.findById(id, date).orElseThrow(DisciplineGroupService::notFound);
    }

    private static ApiException notFound() {
        return new ApiException(ApiProblem.of(404, "El grupo no existe", "GROUP_NOT_FOUND"));
    }

    /** Hoy en Argentina: el reloj de la aplicación está en la zona del club. */
    private LocalDate today() {
        return LocalDate.now(clock);
    }
}
