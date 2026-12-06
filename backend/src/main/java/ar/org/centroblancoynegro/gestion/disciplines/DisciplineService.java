package ar.org.centroblancoynegro.gestion.disciplines;

import ar.org.centroblancoynegro.gestion.accounts.Account;
import ar.org.centroblancoynegro.gestion.accounts.AccountRepository;
import ar.org.centroblancoynegro.gestion.accounts.AccountType;
import ar.org.centroblancoynegro.gestion.disciplines.DisciplineDtos.AccountSummary;
import ar.org.centroblancoynegro.gestion.disciplines.DisciplineDtos.DisciplineRequest;
import ar.org.centroblancoynegro.gestion.disciplines.DisciplineDtos.DisciplineResponse;
import ar.org.centroblancoynegro.gestion.disciplines.DisciplineDtos.DisciplineSummary;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiExceptionHandler;
import ar.org.centroblancoynegro.gestion.web.ApiProblem;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * Catálogo de disciplinas (US-17).
 *
 * <p>El precio y la cuenta son sugerencias que se copian al crear un grupo:
 * editarlas no toca {@code discipline_groups}. No hay baja física.
 */
@Service
public class DisciplineService {

    private static final int NAME_MAX = 60;
    private static final int CODE_MAX = 20;
    private static final Pattern COLOR = Pattern.compile("#[0-9A-Fa-f]{6}");
    /** Lo que entra en {@code decimal(12,2)}. */
    private static final BigDecimal FEE_MAX = new BigDecimal("9999999999.99");
    private static final int FEE_DECIMALS = 2;

    private static final Collator COLLATOR = Collator.getInstance(Locale.forLanguageTag("es-AR"));

    private final DisciplineRepository disciplines;
    private final DisciplineGroupCountRepository groupCounts;
    private final AccountRepository accounts;
    private final TransactionTemplate transaction;

    public DisciplineService(DisciplineRepository disciplines,
                             DisciplineGroupCountRepository groupCounts,
                             AccountRepository accounts,
                             PlatformTransactionManager transactionManager) {
        this.disciplines = disciplines;
        this.groupCounts = groupCounts;
        this.accounts = accounts;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /** Todas, activas e inactivas, por nombre. */
    @Transactional(readOnly = true)
    public List<DisciplineResponse> findAll() {
        Map<Integer, Long> counts = groupCounts.countAll();
        return disciplines.findAllBy().stream()
                .sorted(Comparator.comparing(Discipline::getName, COLLATOR))
                .map(d -> toResponse(d, counts.getOrDefault(d.getId(), 0L)))
                .toList();
    }

    public DisciplineResponse create(DisciplineRequest request) {
        return save(() -> {
            Discipline created = disciplines.saveAndFlush(new Discipline(validate(request, null)));
            return toResponse(created, 0);
        });
    }

    public DisciplineResponse update(Integer id, DisciplineRequest request) {
        return save(() -> {
            Discipline discipline = disciplines.findById(id).orElseThrow(() -> new ApiException(
                    ApiProblem.of(404, "La disciplina no existe", "DISCIPLINE_NOT_FOUND")));
            discipline.update(validate(request, id));
            disciplines.flush();
            return toResponse(discipline, groupCounts.count(id));
        });
    }

    /**
     * Si otra persona guardó el mismo código o nombre entre la verificación y la
     * escritura, la base lo rechaza. Se intenta una vez más: la verificación ya
     * encuentra a la otra disciplina y el rechazo sale con su detalle.
     */
    private DisciplineResponse save(Supplier<DisciplineResponse> operation) {
        try {
            return transaction.execute(status -> operation.get());
        } catch (DataIntegrityViolationException exception) {
            return transaction.execute(status -> operation.get());
        }
    }

    // ---- Validaciones --------------------------------------------------------

    /** En este orden: datos faltantes o inválidos, código o nombre repetidos y cuenta de ingresos. */
    private Discipline.Data validate(DisciplineRequest request, Integer ownId) {
        String code = clean(request.code());
        String name = clean(request.name());
        BigDecimal fee = request.suggestedFeeAmount();

        List<String> fields = new ArrayList<>();
        if (code != null && code.length() > CODE_MAX) {
            fields.add("code");
        }
        if (name == null || name.length() > NAME_MAX) {
            fields.add("name");
        }
        if (request.icon() == null || !DisciplineIcons.KEYS.contains(request.icon())) {
            fields.add("icon");
        }
        if (request.colorHex() == null || !COLOR.matcher(request.colorHex()).matches()) {
            fields.add("colorHex");
        }
        if (!isValidFee(fee)) {
            fields.add("suggestedFeeAmount");
        }
        Account account = request.incomeAccountId() == null ? null
                : accounts.findById(request.incomeAccountId()).orElse(null);
        if (request.incomeAccountId() != null && account == null) {
            fields.add("incomeAccountId");
        }
        if (!fields.isEmpty()) {
            throw new ApiException(ApiExceptionHandler.validationError(fields));
        }

        checkUnique(code, name, ownId);
        if (account != null) {
            checkAccount(account);
        }

        return new Discipline.Data(code, name, clean(request.description()), request.icon(), request.colorHex(),
                fee == null ? null : fee.setScale(FEE_DECIMALS), account);
    }

    /** Vacío es «sin sugerencia» y cero es «sin arancel»: los dos valen. */
    private static boolean isValidFee(BigDecimal fee) {
        return fee == null || (fee.signum() >= 0 && fee.compareTo(FEE_MAX) <= 0
                && fee.stripTrailingZeros().scale() <= FEE_DECIMALS);
    }

    /**
     * Código y nombre son únicos entre todas las disciplinas, activas o
     * inactivas, sin distinguir mayúsculas. Si cada uno lo tiene una disciplina
     * distinta, se informa la que tiene el código.
     */
    private void checkUnique(String code, String name, Integer ownId) {
        Optional<Discipline> sameCode = code == null ? Optional.empty()
                : another(disciplines.findByCodeIgnoreCase(code), ownId);
        Optional<Discipline> sameName = another(disciplines.findByNameIgnoreCase(name), ownId);

        List<String> repeated = new ArrayList<>();
        sameCode.ifPresent(d -> repeated.add("code"));
        sameName.ifPresent(d -> repeated.add("name"));
        sameCode.or(() -> sameName).ifPresent(owner -> {
            throw new ApiException(new ApiProblem(409, "Ya existe una disciplina con ese código o nombre",
                    "DUPLICATE_VALUE", Map.of("fields", repeated,
                    "discipline", new DisciplineSummary(owner.getId(), owner.getName()))));
        });
    }

    private static Optional<Discipline> another(List<Discipline> found, Integer ownId) {
        return found.stream().filter(d -> !Objects.equals(d.getId(), ownId)).findFirst();
    }

    /**
     * La cuenta tiene que estar activa, ser imputable y de ingreso. Se verifica
     * al confirmar porque pudo cambiar después de abrir el formulario.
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
            throw new ApiException(new ApiProblem(409, "La cuenta de ingresos no se puede usar",
                    "INVALID_ACCOUNT", Map.of("reason", reason)));
        }
    }

    // ---- Respuesta -----------------------------------------------------------

    private static DisciplineResponse toResponse(Discipline discipline, long groupsCount) {
        return new DisciplineResponse(
                discipline.getId(),
                discipline.getCode(),
                discipline.getName(),
                discipline.getDescription(),
                discipline.getIcon(),
                discipline.getColorHex(),
                discipline.isActive(),
                discipline.getSuggestedFeeAmount(),
                AccountSummary.of(discipline.getIncomeAccount()),
                groupsCount);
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
