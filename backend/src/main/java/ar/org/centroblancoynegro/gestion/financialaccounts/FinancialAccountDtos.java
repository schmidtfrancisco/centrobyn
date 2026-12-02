package ar.org.centroblancoynegro.gestion.financialaccounts;

import ar.org.centroblancoynegro.gestion.accounts.Account;
import ar.org.centroblancoynegro.gestion.financialaccounts.FinancialAccountActivityRepository.Collector;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;

/** Cuerpos de pedido y respuesta de {@code /api/financial-accounts}. */
public final class FinancialAccountDtos {

    private FinancialAccountDtos() {
    }

    /** Alta y edición llevan los mismos datos. */
    public record FinancialAccountRequest(
            String name,
            String code,
            FinancialAccountType accountType,
            Integer accountId) {
    }

    public record AccountSummary(Integer id, String numberCode, String name) {

        static AccountSummary of(Account account) {
            return new AccountSummary(account.getId(), account.getNumberCode(), account.getName());
        }
    }

    public record CollectorSummary(Integer id, String firstName, String lastName) {

        static CollectorSummary of(Collector collector) {
            return collector == null ? null
                    : new CollectorSummary(collector.id(), collector.firstName(), collector.lastName());
        }
    }

    /**
     * @param balance         lo que entró menos lo que salió, con dos decimales
     * @param hasMovements    también cuenta los movimientos anulados
     * @param activeCollector {@code null} si ningún cobrador activo la tiene asignada
     */
    public record FinancialAccountResponse(
            Integer id,
            String name,
            String code,
            FinancialAccountType accountType,
            AccountSummary account,
            BigDecimal balance,
            boolean hasMovements,
            CollectorSummary activeCollector,
            @JsonProperty("isActive") boolean isActive) {
    }
}
