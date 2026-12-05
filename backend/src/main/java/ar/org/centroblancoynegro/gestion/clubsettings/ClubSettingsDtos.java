package ar.org.centroblancoynegro.gestion.clubsettings;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;

/** Cuerpos de pedido y respuesta de {@code /api/club-settings}. */
public final class ClubSettingsDtos {

    private ClubSettingsDtos() {
    }

    /**
     * Lo que guarda la pantalla. Los talonarios piden el número del <em>primer</em>
     * recibo; {@code null} deja el talonario como está.
     */
    public record ClubSettingsRequest(
            String clubName,
            Integer gracePeriodDays,
            Integer paymentDueDay,
            Integer morosityProlongedDays,
            Integer fullMemberCategoryId,
            Integer enrollmentConceptId,
            ReceiptBooksRequest receiptBooks) {
    }

    public record ReceiptBooksRequest(ReceiptBookRequest desk, ReceiptBookRequest collector,
                                      ReceiptBookRequest income) {
    }

    /** @param firstNumber número del primer recibo; {@code null} si no se cambia */
    public record ReceiptBookRequest(Integer firstNumber) {
    }

    /**
     * @param fullMemberCategory {@code null} si no está configurada
     * @param enrollmentConcept  {@code null} si no está configurado
     * @param hasGroups          existe al menos un grupo, activo o no: la categoría de socio pleno no se puede cambiar
     */
    public record ClubSettingsResponse(
            String clubName,
            int gracePeriodDays,
            int paymentDueDay,
            int morosityProlongedDays,
            CategorySummary fullMemberCategory,
            ConceptSummary enrollmentConcept,
            boolean hasGroups,
            ReceiptBooksResponse receiptBooks) {
    }

    public record CategorySummary(Integer id, String name, @JsonProperty("isActive") boolean isActive) {
    }

    /**
     * @param hasIncomeAccount tiene una cuenta de ingreso que se puede usar (activa e imputable)
     * @param currentPrice     precio vigente hoy en Argentina; {@code null} si no tiene
     */
    public record ConceptSummary(Integer id, String name, @JsonProperty("isActive") boolean isActive,
                                 boolean hasIncomeAccount, BigDecimal currentPrice) {
    }

    public record ReceiptBooksResponse(ReceiptBookResponse desk, ReceiptBookResponse collector,
                                       ReceiptBookResponse income) {
    }

    /**
     * @param nextNumber el número que va a llevar el próximo recibo
     * @param locked     ya se emitió al menos un recibo de este talonario (aunque esté anulado)
     */
    public record ReceiptBookResponse(long nextNumber, boolean locked) {
    }
}
