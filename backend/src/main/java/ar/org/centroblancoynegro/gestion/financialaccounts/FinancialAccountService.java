package ar.org.centroblancoynegro.gestion.financialaccounts;

import ar.org.centroblancoynegro.gestion.accounts.Account;
import ar.org.centroblancoynegro.gestion.accounts.AccountRepository;
import ar.org.centroblancoynegro.gestion.accounts.AccountType;
import ar.org.centroblancoynegro.gestion.financialaccounts.FinancialAccountActivityRepository.Collector;
import ar.org.centroblancoynegro.gestion.financialaccounts.FinancialAccountDtos.AccountSummary;
import ar.org.centroblancoynegro.gestion.financialaccounts.FinancialAccountDtos.CollectorSummary;
import ar.org.centroblancoynegro.gestion.financialaccounts.FinancialAccountDtos.FinancialAccountRequest;
import ar.org.centroblancoynegro.gestion.financialaccounts.FinancialAccountDtos.FinancialAccountResponse;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiExceptionHandler;
import ar.org.centroblancoynegro.gestion.web.ApiProblem;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Administración de las cuentas financieras (US-67).
 *
 * <p>Editar o desactivar una cuenta no toca sus movimientos: siguen vigentes
 * y asociados a ella. No hay baja física.
 */
@Service
public class FinancialAccountService {

    private static final int NAME_MAX = 60;
    private static final int CODE_MAX = 20;

    private static final Collator COLLATOR = Collator.getInstance(Locale.forLanguageTag("es-AR"));

    private final FinancialAccountRepository financialAccounts;
    private final FinancialAccountActivityRepository activity;
    private final AccountRepository accounts;

    public FinancialAccountService(FinancialAccountRepository financialAccounts,
                                   FinancialAccountActivityRepository activity,
                                   AccountRepository accounts) {
        this.financialAccounts = financialAccounts;
        this.activity = activity;
        this.accounts = accounts;
    }

    /** Todas, activas e inactivas: primero las activas, cada grupo por nombre. */
    @Transactional(readOnly = true)
    public List<FinancialAccountResponse> findAll() {
        List<FinancialAccount> all = financialAccounts.findAllBy();
        List<Integer> ids = all.stream().map(FinancialAccount::getId).toList();
        Map<Integer, BigDecimal> balances = activity.balances(ids);
        Set<Integer> withMovements = activity.withMovements(ids);
        Map<Integer, Collector> collectors = activity.activeCollectors(ids);

        return all.stream()
                .sorted(Comparator.comparing((FinancialAccount fa) -> !fa.isActive())
                        .thenComparing(FinancialAccount::getName, COLLATOR))
                .map(fa -> toResponse(fa, balances.get(fa.getId()), withMovements.contains(fa.getId()),
                        collectors.get(fa.getId())))
                .toList();
    }

    @Transactional
    public FinancialAccountResponse create(FinancialAccountRequest request) {
        Input input = validate(request);
        checkCodeIsFree(input.code(), null);
        checkAccount(input.account());

        FinancialAccount created = financialAccounts.save(
                new FinancialAccount(input.name(), input.code(), request.accountType(), input.account()));
        return toResponse(created);
    }

    @Transactional
    public FinancialAccountResponse update(Integer id, FinancialAccountRequest request) {
        FinancialAccount financialAccount = find(id);
        Input input = validate(request);
        checkCodeIsFree(input.code(), id);
        checkAccount(input.account());
        if (request.accountType() != financialAccount.getAccountType() && activity.hasMovements(id)) {
            throw new ApiException(ApiProblem.of(409,
                    "No se puede cambiar el tipo de una cuenta con movimientos", "TYPE_CHANGE_NOT_ALLOWED"));
        }

        financialAccount.update(input.name(), input.code(), request.accountType(), input.account());
        return toResponse(financialAccount);
    }

    /** Solo con saldo cero y sin un cobrador activo que la use. Desactivar una inactiva no hace nada. */
    @Transactional
    public void deactivate(Integer id) {
        FinancialAccount financialAccount = find(id);
        if (!financialAccount.isActive()) {
            return;
        }
        BigDecimal balance = activity.balance(id);
        if (balance.signum() != 0) {
            throw new ApiException(new ApiProblem(409, "La cuenta tiene saldo", "NONZERO_BALANCE",
                    Map.of("balance", balance)));
        }
        Collector collector = activity.activeCollector(id);
        if (collector != null) {
            Map<String, Object> details = new LinkedHashMap<>();
            details.put("id", collector.id());
            details.put("firstName", collector.firstName());
            details.put("lastName", collector.lastName());
            throw new ApiException(new ApiProblem(409, "La cuenta es de un cobrador activo",
                    "ACTIVE_COLLECTOR_ACCOUNT", Map.of("collector", details)));
        }
        financialAccount.deactivate();
    }

    @Transactional
    public void reactivate(Integer id) {
        find(id).reactivate();
    }

    // ---- Validaciones --------------------------------------------------------

    /** Datos del pedido ya limpios, con la cuenta del plan encontrada. */
    private record Input(String name, String code, Account account) {
    }

    private Input validate(FinancialAccountRequest request) {
        String name = clean(request.name());
        String code = clean(request.code());

        List<String> fields = new ArrayList<>();
        if (name == null || name.length() > NAME_MAX) {
            fields.add("name");
        }
        if (code != null && code.length() > CODE_MAX) {
            fields.add("code");
        }
        if (request.accountType() == null) {
            fields.add("accountType");
        }
        Account account = request.accountId() == null ? null
                : accounts.findById(request.accountId()).orElse(null);
        if (account == null) {
            fields.add("accountId");
        }
        if (!fields.isEmpty()) {
            throw new ApiException(ApiExceptionHandler.validationError(fields));
        }
        return new Input(name, code, account);
    }

    /** El código es único entre todas las cuentas, activas o inactivas. Sin código no choca. */
    private void checkCodeIsFree(String code, Integer ownId) {
        if (code == null) {
            return;
        }
        financialAccounts.findByCode(code)
                .filter(other -> !Objects.equals(other.getId(), ownId))
                .ifPresent(other -> {
                    Map<String, Object> details = new LinkedHashMap<>();
                    details.put("id", other.getId());
                    details.put("code", other.getCode());
                    details.put("name", other.getName());
                    throw new ApiException(new ApiProblem(409, "Ya existe una cuenta financiera con ese código",
                            "DUPLICATE_CODE", Map.of("financialAccount", details)));
                });
    }

    /**
     * La cuenta del plan tiene que estar activa, ser imputable y de activo. Se
     * verifica al confirmar porque pudo cambiar después de abrir el formulario.
     */
    private static void checkAccount(Account account) {
        String reason = null;
        if (!account.isActive()) {
            reason = "INACTIVE";
        } else if (!account.isPostable()) {
            reason = "NOT_POSTABLE";
        } else if (account.getAccountType() != AccountType.ASSET) {
            reason = "NOT_ASSET";
        }
        if (reason != null) {
            throw new ApiException(new ApiProblem(409, "La cuenta del plan no se puede usar",
                    "INVALID_ACCOUNT", Map.of("reason", reason)));
        }
    }

    private FinancialAccount find(Integer id) {
        return financialAccounts.findById(id).orElseThrow(() -> new ApiException(
                ApiProblem.of(404, "La cuenta financiera no existe", "FINANCIAL_ACCOUNT_NOT_FOUND")));
    }

    // ---- Respuesta -----------------------------------------------------------

    private FinancialAccountResponse toResponse(FinancialAccount financialAccount) {
        financialAccounts.flush();
        Integer id = financialAccount.getId();
        return toResponse(financialAccount, activity.balance(id), activity.hasMovements(id),
                activity.activeCollector(id));
    }

    private static FinancialAccountResponse toResponse(FinancialAccount financialAccount, BigDecimal balance,
                                                       boolean hasMovements, Collector collector) {
        return new FinancialAccountResponse(
                financialAccount.getId(),
                financialAccount.getName(),
                financialAccount.getCode(),
                financialAccount.getAccountType(),
                AccountSummary.of(financialAccount.getAccount()),
                balance == null ? BigDecimal.ZERO.setScale(2) : balance,
                hasMovements,
                CollectorSummary.of(collector),
                financialAccount.isActive());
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
