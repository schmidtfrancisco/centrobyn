package ar.org.centroblancoynegro.gestion.accounts;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Cuerpos de pedido y respuesta de {@code /api/accounts}. */
public final class AccountDtos {

    private AccountDtos() {
    }

    public record CreateAccountRequest(
            Integer parentId,
            String numberCode,
            String code,
            String name,
            AccountType accountType,
            @JsonProperty("isPostable") Boolean isPostable) {
    }

    public record UpdateAccountRequest(
            String name,
            AccountType accountType,
            @JsonProperty("isPostable") Boolean isPostable) {
    }

    public record AccountResponse(
            Integer id,
            Integer parentId,
            String numberCode,
            String code,
            String name,
            AccountType accountType,
            @JsonProperty("isPostable") boolean isPostable,
            @JsonProperty("isActive") boolean isActive) {

        static AccountResponse of(Account account) {
            return new AccountResponse(account.getId(), account.getParentId(), account.getNumberCode(),
                    account.getCode(), account.getName(), account.getAccountType(),
                    account.isPostable(), account.isActive());
        }
    }
}
