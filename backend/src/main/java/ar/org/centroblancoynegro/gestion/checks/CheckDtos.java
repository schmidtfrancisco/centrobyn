package ar.org.centroblancoynegro.gestion.checks;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Los datos de un cheque, como se cargan y como se devuelven (US-59). */
public final class CheckDtos {

    private CheckDtos() {
    }

    /**
     * @param dueDate      la fecha de pago
     * @param isElectronic {@code null} es que no
     * @param issuerName   quién lo libra; opcional
     * @param issuerTaxId  el CUIT de quien lo libra, con o sin guiones; opcional
     */
    public record CheckRequest(String number, String bank, BigDecimal amount, LocalDate issueDate, LocalDate dueDate,
                               @JsonProperty("isElectronic") Boolean isElectronic, String issuerName,
                               String issuerTaxId) {
    }

    /** @param issuerTaxId solo los dígitos */
    public record CheckResponse(Long id, String number, String bank, BigDecimal amount, LocalDate issueDate,
                                LocalDate dueDate, @JsonProperty("isElectronic") boolean isElectronic,
                                String issuerName, String issuerTaxId, CheckStatus status) {
    }
}
