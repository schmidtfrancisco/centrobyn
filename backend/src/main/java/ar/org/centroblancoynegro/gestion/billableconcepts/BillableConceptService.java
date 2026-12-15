package ar.org.centroblancoynegro.gestion.billableconcepts;

import ar.org.centroblancoynegro.gestion.accounts.Account;
import ar.org.centroblancoynegro.gestion.accounts.AccountRepository;
import ar.org.centroblancoynegro.gestion.accounts.IncomeAccounts;
import ar.org.centroblancoynegro.gestion.billableconcepts.BillableConceptDtos.ConceptReference;
import ar.org.centroblancoynegro.gestion.billableconcepts.BillableConceptDtos.ConceptResponse;
import ar.org.centroblancoynegro.gestion.billableconcepts.BillableConceptDtos.CreateConceptRequest;
import ar.org.centroblancoynegro.gestion.billableconcepts.BillableConceptDtos.UpdateConceptRequest;
import ar.org.centroblancoynegro.gestion.billableconcepts.BillableConceptRepository.Scope;
import ar.org.centroblancoynegro.gestion.clubsettings.ClubSettingsRepository;
import ar.org.centroblancoynegro.gestion.disciplinegroups.CurrentGroups;
import ar.org.centroblancoynegro.gestion.disciplinegroups.DisciplineGroup;
import ar.org.centroblancoynegro.gestion.disciplinegroups.DisciplineGroupRepository;
import ar.org.centroblancoynegro.gestion.disciplines.DisciplineRepository;
import ar.org.centroblancoynegro.gestion.membercategories.MemberCategory;
import ar.org.centroblancoynegro.gestion.membercategories.MemberCategoryRepository;
import ar.org.centroblancoynegro.gestion.members.Member;
import ar.org.centroblancoynegro.gestion.members.MemberRepository;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiExceptionHandler;
import ar.org.centroblancoynegro.gestion.web.ApiProblem;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.text.Collator;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Catálogo de conceptos cobrables (US-79). Los conceptos iniciales nacen con su
 * grupo (US-19) o su categoría (US-12); acá se crean los esporádicos y los
 * adicionales, y se mantienen todos. Nada de esto toca los cargos ya emitidos,
 * que guardan su propia descripción, importe y cuenta.
 *
 * <p>Toda escritura bloquea primero el grupo o la categoría y después el
 * concepto. Así, los cambios a los conceptos de un mismo grupo o categoría van
 * de a uno y lo que se valida sigue valiendo al guardar.
 */
@Service
public class BillableConceptService {

    private static final int NAME_MAX = 80;
    private static final int CODE_MAX = 30;

    /**
     * Agregado que toma el concepto general cuando deja de ser el por defecto:
     * la base solo acepta sin agregado al por defecto ({@code ck_bc_named}).
     */
    private static final String GENERAL_NAME = "General";

    private static final Collator COLLATOR = Collator.getInstance(Locale.forLanguageTag("es-AR"));

    /** El por defecto primero y los demás en el orden en que se crearon. */
    private static final Comparator<ConceptResponse> DEFAULT_FIRST = Comparator
            .comparing((ConceptResponse concept) -> !concept.isDefault())
            .thenComparing(ConceptResponse::id);

    private static final Comparator<ConceptResponse> BY_CATEGORY = Comparator
            .comparing((ConceptResponse concept) -> concept.category().name(), COLLATOR)
            .thenComparing(concept -> concept.category().id())
            .thenComparing(DEFAULT_FIRST);

    private static final Comparator<ConceptResponse> BY_GROUP = Comparator
            .comparing((ConceptResponse concept) -> concept.group().discipline().name(), COLLATOR)
            .thenComparing(concept -> concept.group().discipline().id())
            .thenComparing(concept -> concept.group().name(), COLLATOR)
            .thenComparing(concept -> concept.group().id())
            .thenComparing(DEFAULT_FIRST);

    /** Por tipo. Los esporádicos quedan como salen de la consulta: los activos primero y por nombre. */
    private static final Comparator<ConceptResponse> CATALOG_ORDER = Comparator
            .comparing(ConceptResponse::chargeType)
            .thenComparing((a, b) -> switch (a.chargeType()) {
                case MEMBERSHIP -> BY_CATEGORY.compare(a, b);
                case ACTIVITY -> BY_GROUP.compare(a, b);
                case OTHER -> 0;
            });

    private final BillableConceptQueryRepository queries;
    private final BillableConceptRepository concepts;
    private final DisciplineGroupRepository groups;
    private final DisciplineRepository disciplines;
    private final MemberCategoryRepository categories;
    private final AccountRepository accounts;
    private final MemberRepository members;
    private final ClubSettingsRepository settings;
    private final Clock clock;
    private final TransactionTemplate transaction;

    public BillableConceptService(BillableConceptQueryRepository queries,
                                  BillableConceptRepository concepts,
                                  DisciplineGroupRepository groups,
                                  DisciplineRepository disciplines,
                                  MemberCategoryRepository categories,
                                  AccountRepository accounts,
                                  MemberRepository members,
                                  ClubSettingsRepository settings,
                                  Clock clock,
                                  PlatformTransactionManager transactionManager) {
        this.queries = queries;
        this.concepts = concepts;
        this.groups = groups;
        this.disciplines = disciplines;
        this.categories = categories;
        this.accounts = accounts;
        this.members = members;
        this.settings = settings;
        this.clock = clock;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /**
     * @param memberId {@code null}: sin señalar ninguno; con uno, señala el que se le aplicaría en el grupo
     *                 pedido (sin grupo, ninguno)
     */
    @Transactional(readOnly = true)
    public List<ConceptResponse> find(ChargeType type, Integer disciplineId, Integer disciplineGroupId,
                                      Integer memberId) {
        List<ConceptResponse> found = queries.find(type, disciplineId, disciplineGroupId, today()).stream()
                .sorted(CATALOG_ORDER)
                .toList();
        if (memberId == null) {
            return found;
        }
        Member member = members.findById(memberId)
                .orElseThrow(() -> new ApiException(ApiProblem.of(404, "El socio no existe", "MEMBER_NOT_FOUND")));
        Integer applicableId = disciplineGroupId == null ? null
                : queries.findApplicable(disciplineGroupId, member.getCategory().getId(), today())
                        .map(ConceptResponse::id)
                        .orElse(null);
        return found.stream().map(concept -> concept.withApplicable(concept.id().equals(applicableId))).toList();
    }

    // ---- Alta y edición ------------------------------------------------------

    /**
     * En este orden: datos faltantes, inválidos o que no son del tipo; grupo,
     * disciplina y categoría activos; código o agregado repetidos; tarifa por
     * categoría repetida, y cuenta de ingresos.
     */
    public ConceptResponse create(CreateConceptRequest request) {
        if (request.chargeType() == null) {
            rejectInvalid(List.of("chargeType"));
        }
        return save(() -> {
            BillableConcept concept = switch (request.chargeType()) {
                case OTHER -> newOther(request);
                case ACTIVITY -> newActivity(request);
                case MEMBERSHIP -> newMembership(request);
            };
            return toResponse(concepts.save(concept));
        });
    }

    private BillableConcept newOther(CreateConceptRequest request) {
        List<String> fields = new ArrayList<>();
        OtherData data = readOther(request.name(), request.code(), request.incomeAccountId(), fields);
        requireAbsent(request.disciplineGroupId(), "disciplineGroupId", fields);
        requireAbsent(request.memberCategoryId(), "memberCategoryId", fields);
        rejectInvalid(fields);

        checkOther(data, null);
        return BillableConcept.other(data.name(), data.code(), data.account());
    }

    private BillableConcept newActivity(CreateConceptRequest request) {
        DisciplineGroup group = lockGroup(request.disciplineGroupId());
        MemberCategory category = lockCategory(request.memberCategoryId());

        List<String> fields = new ArrayList<>();
        String name = readSuffix(request.name(), true, fields);
        requireNoOtherData(request.code(), request.incomeAccountId(), fields);
        if (group == null) {
            fields.add("disciplineGroupId");
        }
        if (request.memberCategoryId() != null && category == null) {
            fields.add("memberCategoryId");
        }
        rejectInvalid(fields);

        CurrentGroups.check(group);
        if (category != null) {
            checkCategoryActive(category);
        }
        List<BillableConcept> siblings = concepts.findByDisciplineGroupIdAndActiveTrue(group.getId());
        checkUniqueSuffix(name, siblings, null);
        if (category != null) {
            checkUniqueRate(category, siblings);
        }
        return BillableConcept.activity(name, group, category);
    }

    private BillableConcept newMembership(CreateConceptRequest request) {
        MemberCategory category = lockCategory(request.memberCategoryId());

        List<String> fields = new ArrayList<>();
        String name = readSuffix(request.name(), true, fields);
        requireNoOtherData(request.code(), request.incomeAccountId(), fields);
        requireAbsent(request.disciplineGroupId(), "disciplineGroupId", fields);
        if (category == null) {
            fields.add("memberCategoryId");
        }
        rejectInvalid(fields);

        checkCategoryActive(category);
        checkUniqueSuffix(name,
                concepts.findByMemberCategoryIdAndDisciplineGroupIsNullAndActiveTrue(category.getId()), null);
        return BillableConcept.membership(name, category);
    }

    /**
     * En los esporádicos, el nombre, el código y la cuenta. En los demás, solo
     * el agregado: es obligatorio salvo en el por defecto, y no se puede repetir
     * entre los activos (uno inactivo se controla al reactivarlo).
     */
    public ConceptResponse update(Integer id, UpdateConceptRequest request) {
        return save(() -> {
            BillableConcept concept = lockConcept(id);
            List<String> fields = new ArrayList<>();
            if (concept.getChargeType() == ChargeType.OTHER) {
                OtherData data = readOther(request.name(), request.code(), request.incomeAccountId(), fields);
                rejectInvalid(fields);
                checkOther(data, id);
                concept.updateOther(data.name(), data.code(), data.account());
            } else {
                String name = readSuffix(request.name(), !concept.isDefaultConcept(), fields);
                requireNoOtherData(request.code(), request.incomeAccountId(), fields);
                rejectInvalid(fields);
                if (name != null && concept.isActive()) {
                    checkUniqueSuffix(name, activeSiblings(concept), id);
                }
                concept.rename(name);
            }
            return toResponse(concept);
        });
    }

    /**
     * El código es único en todo el catálogo y no hay una fila que bloquear para
     * cuidarlo: si otra persona lo usó entre la verificación y la escritura, la
     * base lo rechaza. Se intenta una vez más: la verificación ya encuentra al
     * otro concepto y el rechazo sale con su detalle.
     */
    private ConceptResponse save(Supplier<ConceptResponse> operation) {
        try {
            return transaction.execute(status -> operation.get());
        } catch (DataIntegrityViolationException exception) {
            return transaction.execute(status -> operation.get());
        }
    }

    // ---- Por defecto, desactivar y reactivar ---------------------------------

    /** El anterior deja de serlo en la misma transacción, y se escribe antes: la base no admite dos a la vez. */
    @Transactional
    public ConceptResponse makeDefault(Integer id) {
        BillableConcept concept = lockConcept(id);
        String reason = null;
        if (concept.getChargeType() == ChargeType.OTHER) {
            reason = "OTHER";
        } else if (concept.getChargeType() == ChargeType.ACTIVITY && concept.getMemberCategory() != null) {
            reason = "CATEGORY_RATE";
        } else if (!concept.isActive()) {
            reason = "INACTIVE";
        }
        if (reason != null) {
            throw new ApiException(new ApiProblem(409, "El concepto no se puede marcar como por defecto",
                    "CANNOT_MAKE_DEFAULT", Map.of("reason", reason)));
        }

        if (!concept.isDefaultConcept()) {
            List<BillableConcept> siblings = activeSiblings(concept);
            siblings.stream()
                    .filter(BillableConcept::isDefaultConcept)
                    .forEach(previous -> previous.unmarkDefault(ownSuffix(previous, siblings)));
            concepts.flush();
            concept.markDefault();
        }
        return toResponse(concept);
    }

    /** Desactivar uno que ya está inactivo no cambia nada. */
    @Transactional
    public ConceptResponse deactivate(Integer id) {
        // Antes que el concepto: mientras dura, nadie lo puede configurar como el de inscripción.
        Integer enrollmentConceptId = settings.findForShare().enrollmentConceptId();
        BillableConcept concept = lockConcept(id);
        if (concept.isActive()) {
            if (concept.isDefaultConcept()) {
                throw cannotDeactivate("Primero hay que marcar otro concepto como por defecto", "DEFAULT");
            }
            if (id.equals(enrollmentConceptId)) {
                throw cannotDeactivate("Es el concepto de inscripción del club", "ENROLLMENT_CONCEPT");
            }
            concept.deactivate();
        }
        return toResponse(concept);
    }

    /** Vuelve sin marcarse por defecto. Reactivar uno que ya está activo no cambia nada. */
    @Transactional
    public ConceptResponse reactivate(Integer id) {
        BillableConcept concept = lockConcept(id);
        if (!concept.isActive()) {
            if (concept.getChargeType() != ChargeType.OTHER) {
                prepareReactivation(concept);
            }
            concept.reactivate();
        }
        return toResponse(concept);
    }

    private void prepareReactivation(BillableConcept concept) {
        DisciplineGroup group = concept.getDisciplineGroup();
        MemberCategory category = concept.getMemberCategory();
        if (group != null) {
            CurrentGroups.check(group);
        }
        if (category != null) {
            checkCategoryActive(category);
        }
        List<BillableConcept> siblings = activeSiblings(concept);
        if (concept.getName() != null) {
            checkUniqueSuffix(concept.getName(), siblings, concept.getId());
        }
        if (group != null && category != null) {
            checkUniqueRate(category, siblings);
        }
        concept.unmarkDefault(ownSuffix(concept, siblings));
    }

    private static ApiException cannotDeactivate(String title, String reason) {
        return new ApiException(new ApiProblem(409, title, "CANNOT_DEACTIVATE", Map.of("reason", reason)));
    }

    /** Su agregado o, si no tiene, «General» («General 2», etc. si otro activo ya lo usa). */
    private static String ownSuffix(BillableConcept concept, List<BillableConcept> siblings) {
        if (concept.getName() != null) {
            return concept.getName();
        }
        String name = GENERAL_NAME;
        for (int number = 2; isSuffixTaken(name, siblings, concept.getId()); number++) {
            name = GENERAL_NAME + " " + number;
        }
        return name;
    }

    // ---- Bloqueos ------------------------------------------------------------

    /** El concepto bloqueado hasta el final de la transacción, después de su grupo y su categoría. */
    private BillableConcept lockConcept(Integer id) {
        Scope scope = concepts.findScope(id).orElseThrow(BillableConceptService::notFound);
        lockGroup(scope.getGroupId());
        lockCategory(scope.getCategoryId());
        return concepts.findByIdForUpdate(id).orElseThrow(BillableConceptService::notFound);
    }

    /** El grupo y después su disciplina, en el mismo orden que la edición del grupo. */
    private DisciplineGroup lockGroup(Integer id) {
        DisciplineGroup group = id == null ? null : groups.findByIdForUpdate(id).orElse(null);
        if (group != null) {
            disciplines.findByIdForUpdate(group.getDiscipline().getId());
        }
        return group;
    }

    private MemberCategory lockCategory(Integer id) {
        return id == null ? null : categories.findByIdForUpdate(id).orElse(null);
    }

    // ---- Validaciones --------------------------------------------------------

    /** Los datos de un esporádico. */
    private record OtherData(String name, String code, Account account) {
    }

    private OtherData readOther(String rawName, String rawCode, Integer accountId, List<String> fields) {
        String name = clean(rawName);
        String code = clean(rawCode);
        if (name == null || name.length() > NAME_MAX) {
            fields.add("name");
        }
        if (code == null || code.length() > CODE_MAX) {
            fields.add("code");
        }
        Account account = accountId == null ? null : accounts.findById(accountId).orElse(null);
        if (accountId != null && account == null) {
            fields.add("incomeAccountId");
        }
        return new OtherData(name, code, account);
    }

    /** El agregado de un concepto de grupo o categoría. */
    private static String readSuffix(String rawName, boolean required, List<String> fields) {
        String name = clean(rawName);
        if (name == null ? required : name.length() > NAME_MAX) {
            fields.add("name");
        }
        return name;
    }

    /** El código y la cuenta propia son solo de los esporádicos. */
    private static void requireNoOtherData(String code, Integer incomeAccountId, List<String> fields) {
        requireAbsent(clean(code), "code", fields);
        requireAbsent(incomeAccountId, "incomeAccountId", fields);
    }

    private static void requireAbsent(Object value, String field, List<String> fields) {
        if (value != null) {
            fields.add(field);
        }
    }

    private static void rejectInvalid(List<String> fields) {
        if (!fields.isEmpty()) {
            throw new ApiException(ApiExceptionHandler.validationError(fields));
        }
    }

    /** El código no se repite en todo el catálogo, tampoco con uno inactivo, sin distinguir mayúsculas. */
    private void checkOther(OtherData data, Integer ownId) {
        concepts.findByCodeIgnoreCase(data.code()).stream()
                .filter(other -> !Objects.equals(other.getId(), ownId))
                .findFirst()
                .ifPresent(owner -> {
                    // Solo los esporádicos tienen código, y su nombre completo es su nombre.
                    throw new ApiException(new ApiProblem(409, "Ya existe un concepto con ese código",
                            "DUPLICATE_VALUE", Map.of("fields", List.of("code"),
                            "concept", new ConceptReference(owner.getId(), owner.getName()))));
                });
        if (data.account() != null) {
            IncomeAccounts.check(data.account());
        }
    }

    private static void checkCategoryActive(MemberCategory category) {
        if (!category.isActive()) {
            throw new ApiException(ApiProblem.of(409, "La categoría está desactivada", "CATEGORY_INACTIVE"));
        }
    }

    /** Los activos del mismo grupo o, si es de cuota societaria, de la misma categoría. */
    private List<BillableConcept> activeSiblings(BillableConcept concept) {
        return concept.getDisciplineGroup() != null
                ? concepts.findByDisciplineGroupIdAndActiveTrue(concept.getDisciplineGroup().getId())
                : concepts.findByMemberCategoryIdAndDisciplineGroupIsNullAndActiveTrue(
                        concept.getMemberCategory().getId());
    }

    private static void checkUniqueSuffix(String name, List<BillableConcept> siblings, Integer ownId) {
        if (isSuffixTaken(name, siblings, ownId)) {
            throw new ApiException(new ApiProblem(409, "Ya existe un concepto activo con ese agregado",
                    "DUPLICATE_VALUE", Map.of("fields", List.of("name"))));
        }
    }

    /** Sin distinguir mayúsculas. */
    private static boolean isSuffixTaken(String name, List<BillableConcept> siblings, Integer ownId) {
        return siblings.stream()
                .anyMatch(other -> name.equalsIgnoreCase(other.getName()) && !other.getId().equals(ownId));
    }

    private static void checkUniqueRate(MemberCategory category, List<BillableConcept> siblings) {
        boolean repeated = siblings.stream()
                .map(BillableConcept::getMemberCategory)
                .anyMatch(other -> other != null && other.getId().equals(category.getId()));
        if (repeated) {
            throw new ApiException(ApiProblem.of(409, "El grupo ya tiene una tarifa activa para esa categoría",
                    "DUPLICATE_CATEGORY_RATE"));
        }
    }

    // ---- Respuesta -----------------------------------------------------------

    /** Escribe lo pendiente y lee el concepto como queda en el listado. */
    private ConceptResponse toResponse(BillableConcept concept) {
        concepts.flush();
        return queries.findById(concept.getId(), today()).orElseThrow(BillableConceptService::notFound);
    }

    private static ApiException notFound() {
        return new ApiException(ApiProblem.of(404, "El concepto no existe", "CONCEPT_NOT_FOUND"));
    }

    /** Hoy en Argentina: el reloj de la aplicación está en la zona del club. */
    private LocalDate today() {
        return LocalDate.now(clock);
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
