package ar.org.centroblancoynegro.gestion.membercategories;

import ar.org.centroblancoynegro.gestion.accounts.Account;
import ar.org.centroblancoynegro.gestion.accounts.AccountRepository;
import ar.org.centroblancoynegro.gestion.accounts.AccountType;
import ar.org.centroblancoynegro.gestion.membercategories.MemberCategoryDtos.AccountSummary;
import ar.org.centroblancoynegro.gestion.membercategories.MemberCategoryDtos.MemberCategoryRequest;
import ar.org.centroblancoynegro.gestion.membercategories.MemberCategoryDtos.MemberCategoryResponse;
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
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Catálogo de categorías de socio (US-12).
 *
 * <p>Editar una categoría no toca a sus socios (la referencian por id) ni a
 * los cargos ya emitidos (guardan su propia descripción y cuenta). Editar el
 * rango de edad no reclasifica a nadie. No hay baja física.
 */
@Service
public class MemberCategoryService {

    private static final int NAME_MAX = 60;
    private static final int CODE_MAX = 20;
    private static final int AGE_MIN = 0;
    private static final int AGE_MAX = 120;

    private static final Collator COLLATOR = Collator.getInstance(Locale.forLanguageTag("es-AR"));

    /** Activas primero; dentro de cada grupo, por edad mínima (las sin mínimo al final) y nombre. */
    private static final Comparator<MemberCategory> ORDER =
            Comparator.comparing((MemberCategory c) -> !c.isActive())
                    .thenComparing(MemberCategory::getMinAge, Comparator.nullsLast(Comparator.naturalOrder()))
                    .thenComparing(MemberCategory::getName, COLLATOR);

    private final MemberCategoryRepository categories;
    private final MemberCategoryStatsRepository stats;
    private final MembershipConceptRepository concepts;
    private final AccountRepository accounts;
    private final Clock clock;

    public MemberCategoryService(MemberCategoryRepository categories,
                                 MemberCategoryStatsRepository stats,
                                 MembershipConceptRepository concepts,
                                 AccountRepository accounts,
                                 Clock clock) {
        this.categories = categories;
        this.stats = stats;
        this.concepts = concepts;
        this.accounts = accounts;
        this.clock = clock;
    }

    /** Todas, activas e inactivas, con su precio vigente y sus socios activos. */
    @Transactional(readOnly = true)
    public List<MemberCategoryResponse> findAll() {
        List<MemberCategory> all = categories.findAllBy();
        List<Integer> ids = all.stream().map(MemberCategory::getId).toList();
        Map<Integer, BigDecimal> prices = stats.currentPrices(ids, today());
        Map<Integer, Long> counts = stats.memberCounts(ids);

        return all.stream()
                .sorted(ORDER)
                .map(c -> toResponse(c, prices.get(c.getId()), counts.getOrDefault(c.getId(), 0L)))
                .toList();
    }

    /** Crea la categoría, activa, junto con su concepto de cuota societaria: las dos cosas o ninguna. */
    @Transactional
    public MemberCategoryResponse create(MemberCategoryRequest request) {
        MemberCategory.Data data = validate(request, null);

        MemberCategory created = categories.save(new MemberCategory(data));
        concepts.createDefault(created.getId());
        return toResponse(created);
    }

    @Transactional
    public MemberCategoryResponse update(Integer id, MemberCategoryRequest request) {
        MemberCategory category = categories.findById(id).orElseThrow(() -> new ApiException(
                ApiProblem.of(404, "La categoría no existe", "MEMBER_CATEGORY_NOT_FOUND")));
        category.update(validate(request, id));
        return toResponse(category);
    }

    // ---- Validaciones --------------------------------------------------------

    /**
     * En este orden: datos faltantes o inválidos, rango de edad, código o
     * nombre repetidos y cuenta de ingreso. Un rango que se superpone con el de
     * otra categoría no se rechaza: el formulario solo avisa.
     */
    private MemberCategory.Data validate(MemberCategoryRequest request, Integer ownId) {
        String code = clean(request.code());
        String name = clean(request.name());
        String description = clean(request.description());

        List<String> fields = new ArrayList<>();
        if (code != null && code.length() > CODE_MAX) {
            fields.add("code");
        }
        if (name == null || name.length() > NAME_MAX) {
            fields.add("name");
        }
        if (!isValidAge(request.minAge())) {
            fields.add("minAge");
        }
        if (!isValidAge(request.maxAge())) {
            fields.add("maxAge");
        }
        Account account = request.incomeAccountId() == null ? null
                : accounts.findById(request.incomeAccountId()).orElse(null);
        if (request.incomeAccountId() != null && account == null) {
            fields.add("incomeAccountId");
        }
        if (!fields.isEmpty()) {
            throw new ApiException(ApiExceptionHandler.validationError(fields));
        }

        if (request.minAge() != null && request.maxAge() != null && request.minAge() > request.maxAge()) {
            throw new ApiException(ApiProblem.of(400,
                    "La edad mínima no puede ser mayor que la máxima", "INVALID_AGE_RANGE"));
        }

        checkUnique(code, name, ownId);
        if (account != null) {
            checkAccount(account);
        }

        return new MemberCategory.Data(code, name, description, request.minAge(), request.maxAge(),
                Boolean.TRUE.equals(request.chargesEnrollment()), account);
    }

    private static boolean isValidAge(Integer age) {
        return age == null || (age >= AGE_MIN && age <= AGE_MAX);
    }

    /** Código y nombre son únicos entre todas las categorías, activas o inactivas, sin distinguir mayúsculas. */
    private void checkUnique(String code, String name, Integer ownId) {
        List<String> repeated = new ArrayList<>();
        if (code != null && categories.findByCodeIgnoreCase(code).stream()
                .anyMatch(other -> !Objects.equals(other.getId(), ownId))) {
            repeated.add("code");
        }
        if (categories.findByNameIgnoreCase(name).stream()
                .anyMatch(other -> !Objects.equals(other.getId(), ownId))) {
            repeated.add("name");
        }
        if (!repeated.isEmpty()) {
            throw new ApiException(new ApiProblem(409, "Ya existe una categoría con ese código o nombre",
                    "DUPLICATED_VALUE", Map.of("fields", repeated)));
        }
    }

    /**
     * La cuenta de ingreso tiene que estar activa, ser imputable y de ingreso.
     * Se verifica al confirmar porque pudo cambiar después de abrir el formulario.
     */
    private static void checkAccount(Account account) {
        String reason = null;
        if (!account.isActive()) {
            reason = "INACTIVE";
        } else if (!account.isPostable()) {
            reason = "NOT_POSTABLE";
        } else if (account.getAccountType() != AccountType.INCOME) {
            reason = "NOT_INCOME";
        }
        if (reason != null) {
            throw new ApiException(new ApiProblem(409, "La cuenta de ingreso no se puede usar",
                    "INVALID_ACCOUNT", Map.of("reason", reason)));
        }
    }

    // ---- Respuesta -----------------------------------------------------------

    private MemberCategoryResponse toResponse(MemberCategory category) {
        categories.flush();
        Set<Integer> ids = Set.of(category.getId());
        return toResponse(category, stats.currentPrices(ids, today()).get(category.getId()),
                stats.memberCounts(ids).getOrDefault(category.getId(), 0L));
    }

    private static MemberCategoryResponse toResponse(MemberCategory category, BigDecimal currentPrice,
                                                     long membersCount) {
        return new MemberCategoryResponse(
                category.getId(),
                category.getCode(),
                category.getName(),
                category.getDescription(),
                category.getMinAge(),
                category.getMaxAge(),
                category.isChargesEnrollment(),
                AccountSummary.of(category.getIncomeAccount()),
                currentPrice,
                membersCount,
                category.isActive());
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
