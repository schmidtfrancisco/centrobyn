package ar.org.centroblancoynegro.gestion.collectionfollowup;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Respuestas del seguimiento de cobradores (US-83). {@code month} es {@code AAAA-MM};
 * los nombres van como {@code Apellido, Nombre}.
 */
public final class CollectionFollowUpDtos {

    private CollectionFollowUpDtos() {
    }

    public record CollectorReference(Integer id, String name, boolean isActive) {
    }

    /**
     * El resumen de la cartera de un cobrador en el mes.
     *
     * @param assigned        cuántos socios tiene la cartera
     * @param collectedAmount lo que suman los pagos de las visitas cobradas
     * @param unrendered      el saldo de hoy de su cuenta financiera, sea cual sea el mes
     */
    public record CollectorSummary(CollectorReference collector, int assigned, int pending, int collected,
                                   BigDecimal collectedAmount, int alreadyPaid, int willPayLater, int notHome,
                                   int refused, int moved, BigDecimal unrendered) {
    }

    /** @param collectors los que tuvieron cartera en el mes, activos o no, por nombre */
    public record FollowUpResponse(String month, List<CollectorSummary> collectors) {
    }

    public record VisitCollector(Integer id, String name) {
    }

    public record VisitMember(Integer id, int memberNumber, String name, String phone) {
    }

    public record VisitPayment(Long id, String receiptNumber, BigDecimal amount) {
    }

    /**
     * Una visita de la cartera.
     *
     * @param debt    la suma de hoy de los cargos pendientes del socio, de cualquier período
     * @param payment solo en una visita cobrada
     */
    public record Visit(Long id, VisitCollector collector, VisitMember member, BigDecimal debt, VisitResult result,
                        LocalDate visitedOn, String notes, VisitPayment payment) {
    }

    public record VisitsResponse(String month, List<Visit> items) {
    }
}
