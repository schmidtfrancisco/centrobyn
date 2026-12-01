package ar.org.centroblancoynegro.gestion.accounts;

import ar.org.centroblancoynegro.gestion.accounts.AccountDtos.AccountResponse;
import ar.org.centroblancoynegro.gestion.accounts.AccountDtos.CreateAccountRequest;
import ar.org.centroblancoynegro.gestion.accounts.AccountDtos.UpdateAccountRequest;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiExceptionHandler;
import ar.org.centroblancoynegro.gestion.web.ApiProblem;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Administración del plan de cuentas (US-63).
 *
 * <p>No se controla la coherencia del árbol (títulos imputables, hijas debajo
 * de imputables): es un riesgo asumido. Cambiar el nombre, el tipo o si es
 * imputable no toca los movimientos, que siguen imputados a la cuenta.
 */
@Service
public class AccountService {

    private static final int NUMBER_CODE_MAX = 20;
    private static final int CODE_MAX = 20;
    private static final int NAME_MAX = 80;

    private final AccountRepository accounts;
    private final AccountUsageRepository usage;

    public AccountService(AccountRepository accounts, AccountUsageRepository usage) {
        this.accounts = accounts;
        this.usage = usage;
    }

    @Transactional(readOnly = true)
    public List<AccountResponse> findAll() {
        return accounts.findAllByOrderByNumberCodeAsc().stream().map(AccountResponse::of).toList();
    }

    @Transactional
    public AccountResponse create(CreateAccountRequest request) {
        String numberCode = clean(request.numberCode());
        String code = clean(request.code());
        String name = clean(request.name());

        List<String> fields = new ArrayList<>();
        if (numberCode == null || numberCode.length() > NUMBER_CODE_MAX) {
            fields.add("numberCode");
        }
        if (code != null && code.length() > CODE_MAX) {
            fields.add("code");
        }
        checkName(name, fields);
        if (request.isPostable() == null) {
            fields.add("isPostable");
        }
        if (request.parentId() != null && !accounts.existsById(request.parentId())) {
            fields.add("parentId");
        }
        if (!fields.isEmpty()) {
            throw new ApiException(ApiExceptionHandler.validationError(fields));
        }

        accounts.findByNumberCode(numberCode).ifPresent(other -> {
            throw duplicate("DUPLICATE_NUMBER_CODE", "Ya existe una cuenta con ese número", other);
        });
        if (code != null) {
            accounts.findByCode(code).ifPresent(other -> {
                throw duplicate("DUPLICATE_CODE", "Ya existe una cuenta con ese código", other);
            });
        }

        Account account = accounts.save(new Account(request.parentId(), numberCode, code, name,
                request.accountType(), request.isPostable()));
        return AccountResponse.of(account);
    }

    @Transactional
    public AccountResponse update(Integer id, UpdateAccountRequest request) {
        Account account = find(id);
        String name = clean(request.name());

        List<String> fields = new ArrayList<>();
        checkName(name, fields);
        if (request.isPostable() == null) {
            fields.add("isPostable");
        }
        if (!fields.isEmpty()) {
            throw new ApiException(ApiExceptionHandler.validationError(fields));
        }

        account.update(name, request.accountType(), request.isPostable());
        return AccountResponse.of(account);
    }

    /** No desasigna la cuenta de la configuración que la usa. */
    @Transactional
    public void deactivate(Integer id) {
        find(id).deactivate();
    }

    @Transactional
    public void reactivate(Integer id) {
        find(id).reactivate();
    }

    /**
     * Baja física: solo se borra lo que nunca generó historia ni está en uso.
     * Si no, se ofrece desactivarla.
     */
    @Transactional
    public void delete(Integer id) {
        Account account = find(id);
        if (accounts.existsByParentId(id)) {
            throw new ApiException(ApiProblem.of(409,
                    "La cuenta tiene cuentas hijas; podés desactivarla", "ACCOUNT_HAS_CHILDREN"));
        }
        if (usage.hasMovements(id)) {
            throw new ApiException(ApiProblem.of(409,
                    "La cuenta tiene movimientos; podés desactivarla", "ACCOUNT_HAS_MOVEMENTS"));
        }
        List<String> usedIn = usage.usedIn(id);
        if (!usedIn.isEmpty()) {
            throw new ApiException(new ApiProblem(409, "La cuenta está asignada en la configuración",
                    "ACCOUNT_IN_USE", Map.of("usedIn", usedIn)));
        }
        accounts.delete(account);
    }

    private Account find(Integer id) {
        return accounts.findById(id).orElseThrow(() -> new ApiException(
                ApiProblem.of(404, "La cuenta no existe", "ACCOUNT_NOT_FOUND")));
    }

    private static void checkName(String name, List<String> fields) {
        if (name == null || name.length() > NAME_MAX) {
            fields.add("name");
        }
    }

    private static ApiException duplicate(String code, String title, Account other) {
        Map<String, Object> account = new LinkedHashMap<>();
        account.put("id", other.getId());
        account.put("numberCode", other.getNumberCode());
        account.put("name", other.getName());
        return new ApiException(new ApiProblem(409, title, code, Map.of("account", account)));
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
