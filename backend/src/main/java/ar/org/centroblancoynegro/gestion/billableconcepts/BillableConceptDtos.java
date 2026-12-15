package ar.org.centroblancoynegro.gestion.billableconcepts;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;

/** Cuerpos de pedido y respuesta de {@code /api/billable-concepts}. */
public final class BillableConceptDtos {

    private BillableConceptDtos() {
    }

    /** Qué datos lleva depende del tipo; los que no le corresponden tienen que venir vacíos. */
    public record CreateConceptRequest(
            ChargeType chargeType,
            String name,
            String code,
            Integer incomeAccountId,
            Integer disciplineGroupId,
            Integer memberCategoryId) {
    }

    /** El tipo, el grupo y la categoría no se editan. El código y la cuenta, solo en los esporádicos. */
    public record UpdateConceptRequest(String name, String code, Integer incomeAccountId) {
    }

    public record DisciplineReference(Integer id, String name) {
    }

    public record GroupReference(Integer id, String name, DisciplineReference discipline) {
    }

    public record CategoryReference(Integer id, String name) {
    }

    public record AccountReference(Integer id, String numberCode, String name) {
    }

    /** El concepto que ya tiene el código que se quiso usar. */
    public record ConceptReference(Integer id, String fullName) {
    }

    /**
     * @param code         solo los esporádicos
     * @param name         el nombre en los esporádicos; en los demás, el agregado ({@code null} en el general)
     * @param group        solo los de actividad
     * @param category     los de cuota societaria y las tarifas por categoría de un grupo
     * @param account      la propia en los esporádicos; en los demás, la del grupo o la categoría
     * @param currentPrice precio vigente hoy; {@code null} si no tiene
     * @param isApplicable si es el que se le aplicaría al socio pedido sin tarifa fija; sin socio, no viene
     */
    public record ConceptResponse(
            Integer id,
            ChargeType chargeType,
            String code,
            String name,
            String fullName,
            @JsonProperty("isDefault") boolean isDefault,
            @JsonProperty("isActive") boolean isActive,
            GroupReference group,
            CategoryReference category,
            AccountReference account,
            BigDecimal currentPrice,
            @JsonProperty("isApplicable") @JsonInclude(JsonInclude.Include.NON_NULL) Boolean isApplicable) {

        ConceptResponse withApplicable(boolean applicable) {
            return new ConceptResponse(id, chargeType, code, name, fullName, isDefault, isActive, group, category,
                    account, currentPrice, applicable);
        }
    }
}
