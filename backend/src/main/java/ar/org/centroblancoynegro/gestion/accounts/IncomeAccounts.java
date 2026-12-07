package ar.org.centroblancoynegro.gestion.accounts;

import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiProblem;

import java.util.Map;

/** Qué cuentas se pueden elegir como cuenta de ingresos. */
public final class IncomeAccounts {

    private IncomeAccounts() {
    }

    /**
     * La cuenta tiene que estar activa, ser imputable y de ingreso. Se verifica
     * al confirmar porque pudo cambiar después de abrir el formulario.
     */
    public static void check(Account account) {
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
}
