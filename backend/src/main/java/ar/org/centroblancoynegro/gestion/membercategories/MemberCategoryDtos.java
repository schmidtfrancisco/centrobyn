package ar.org.centroblancoynegro.gestion.membercategories;

import ar.org.centroblancoynegro.gestion.accounts.Account;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;

/** Cuerpos de pedido y respuesta de {@code /api/member-categories}. */
public final class MemberCategoryDtos {

    private MemberCategoryDtos() {
    }

    /** Alta y edición llevan los mismos datos. */
    public record MemberCategoryRequest(
            String code,
            String name,
            String description,
            Integer minAge,
            Integer maxAge,
            Integer incomeAccountId,
            Boolean chargesEnrollment) {
    }

    public record AccountSummary(Integer id, String numberCode, String name) {

        static AccountSummary of(Account account) {
            return account == null ? null
                    : new AccountSummary(account.getId(), account.getNumberCode(), account.getName());
        }
    }

    /**
     * @param incomeAccount {@code null} si no tiene cuenta de ingreso
     * @param currentPrice  importe vigente hoy de su cuota por defecto; {@code null} si no tiene precio
     * @param membersCount  solo los socios activos
     */
    public record MemberCategoryResponse(
            Integer id,
            String code,
            String name,
            String description,
            Integer minAge,
            Integer maxAge,
            boolean chargesEnrollment,
            AccountSummary incomeAccount,
            BigDecimal currentPrice,
            long membersCount,
            @JsonProperty("isActive") boolean isActive) {
    }
}
