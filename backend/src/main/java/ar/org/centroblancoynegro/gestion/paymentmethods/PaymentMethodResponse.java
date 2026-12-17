package ar.org.centroblancoynegro.gestion.paymentmethods;

import ar.org.centroblancoynegro.gestion.financialaccounts.FinancialAccountType;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Un medio de pago.
 *
 * @param financialAccountType a qué tipo de cuenta puede ir un pago con este medio;
 *                             {@code null} si no tiene restricción
 */
public record PaymentMethodResponse(Integer id, String code, String name,
                                    @JsonProperty("isActive") boolean isActive,
                                    FinancialAccountType financialAccountType) {

    /**
     * Si un pago con este medio puede entrar a una cuenta de ese tipo. La cartera
     * de cheques solo acepta medios de su tipo: uno sin restricción tampoco entra.
     */
    public boolean accepts(FinancialAccountType accountType) {
        return financialAccountType == null
                ? accountType != FinancialAccountType.CHECKS
                : financialAccountType == accountType;
    }
}
