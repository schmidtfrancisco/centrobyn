package ar.org.centroblancoynegro.gestion.charges;

import ar.org.centroblancoynegro.gestion.billableconcepts.ChargeType;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Cuerpos de pedido y respuesta de la emisión de cargos a un socio (US-48). */
public final class ChargeIssueDtos {

    private ChargeIssueDtos() {
    }

    // ---- Previa --------------------------------------------------------------

    /**
     * Lo que se le puede emitir al socio.
     *
     * @param proposedDueDate el día de vencimiento del club en el mes siguiente al actual
     * @param membership      {@code null} si su categoría no tiene un concepto de cuota activo
     * @param others          los esporádicos activos
     * @param periods         los meses pedidos, del más viejo al más reciente
     */
    public record PreviewResponse(LocalDate proposedDueDate, MembershipOption membership, List<GroupOption> groups,
                                  List<ConceptOption> others, List<PeriodPreview> periods) {
    }

    public record MembershipOption(ConceptOption concept) {
    }

    /**
     * @param name         el nombre en los esporádicos; en los demás, el agregado ({@code null} en el general)
     * @param currentPrice precio vigente hoy; {@code null} si no tiene
     */
    public record ConceptOption(Integer id, String name, BigDecimal currentPrice) {
    }

    /**
     * Un grupo donde el socio está inscripto.
     *
     * @param proposedConceptId el que usaría la generación mensual; {@code null} si el grupo no tiene ninguno
     * @param concepts          los activos del grupo, con el propuesto primero
     */
    public record GroupOption(Long enrollmentId, GroupReference group, Integer proposedConceptId,
                              List<ConceptOption> concepts) {
    }

    public record GroupReference(Integer id, String name, DisciplineReference discipline) {
    }

    public record DisciplineReference(Integer id, String name) {
    }

    /** @param unavailable lo que no se emite en ese mes, con su motivo */
    public record PeriodPreview(int year, int month, LocalDate dueDate,
                                @JsonProperty("isPastDue") boolean isPastDue, List<Unavailable> unavailable) {
    }

    /** @param enrollmentId {@code null} en la cuota societaria */
    public record Unavailable(ChargeType chargeType, Long enrollmentId, UnavailableReason reason) {
    }

    public enum UnavailableReason {
        /** Ya tiene un cargo sin anular: de la cuota o, en una actividad, de cualquier concepto del grupo. */
        ALREADY_ISSUED,
        /** El grupo no se cobra en ese mes. */
        NOT_BILLED_MONTH,
        /** Anterior al mes de la inscripción o posterior al de la baja programada. */
        OUTSIDE_ENROLLMENT
    }

    // ---- Emisión -------------------------------------------------------------

    /** @param dueDate vencimiento propio, solo para los meses que ya vencieron; {@code null}: el del período */
    public record IssueRequest(List<PeriodRequest> periods, Boolean membership, List<GroupSelection> groups,
                               List<Integer> otherConceptIds, LocalDate dueDate) {
    }

    public record PeriodRequest(Integer year, Integer month) {
    }

    public record GroupSelection(Long enrollmentId, Integer conceptId) {
    }

    /**
     * @param enrollmentId {@code null} si no es de una actividad
     * @param dueDate      el vencimiento efectivo: el propio si lo tiene, si no el del período
     */
    public record IssuedCharge(Long id, int year, int month, ChargeType chargeType, Long enrollmentId,
                               Integer conceptId, String description, BigDecimal amount, Integer incomeAccountId,
                               Integer billedToPersonId, LocalDate dueDate, ChargeStatus status) {
    }

    public enum MissingReason {
        NO_PRICE, NO_ACCOUNT, NO_GUARDIAN
    }

    /** @param conceptId {@code null} en {@code NO_GUARDIAN}: lo que falta es del socio */
    public record MissingData(MissingReason reason, Integer conceptId) {
    }
}
