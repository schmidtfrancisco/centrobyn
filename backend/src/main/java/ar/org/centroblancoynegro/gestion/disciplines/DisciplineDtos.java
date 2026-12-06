package ar.org.centroblancoynegro.gestion.disciplines;

import ar.org.centroblancoynegro.gestion.accounts.Account;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;

/** Cuerpos de pedido y respuesta de {@code /api/disciplines}. */
public final class DisciplineDtos {

    private DisciplineDtos() {
    }

    /** Alta y edición llevan los mismos datos. */
    public record DisciplineRequest(
            String code,
            String name,
            String description,
            String icon,
            String colorHex,
            BigDecimal suggestedFeeAmount,
            Integer incomeAccountId) {
    }

    public record AccountSummary(Integer id, String numberCode, String name) {

        static AccountSummary of(Account account) {
            return account == null ? null
                    : new AccountSummary(account.getId(), account.getNumberCode(), account.getName());
        }
    }

    /** La disciplina que ya tiene el código o el nombre repetido. */
    public record DisciplineSummary(Integer id, String name) {
    }

    /**
     * @param suggestedFeeAmount {@code null} si no sugiere precio; cero si sugiere gratis
     * @param incomeAccount      {@code null} si no sugiere cuenta
     * @param groupsCount        todos sus grupos, activos e inactivos
     */
    public record DisciplineResponse(
            Integer id,
            String code,
            String name,
            String description,
            String icon,
            String colorHex,
            @JsonProperty("isActive") boolean isActive,
            BigDecimal suggestedFeeAmount,
            AccountSummary incomeAccount,
            long groupsCount) {
    }
}
