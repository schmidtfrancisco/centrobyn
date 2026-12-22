package ar.org.centroblancoynegro.gestion.billingperiods;

import ar.org.centroblancoynegro.gestion.billableconcepts.ChargeType;

import java.math.BigDecimal;
import java.util.List;

public final class BillingGenerationDtos {

    private BillingGenerationDtos() {
    }

    public record Result(BillingPeriodResponse period, int issued, BigDecimal totalAmount) {
    }

    public record MissingConcept(int conceptId, String conceptName, long affected) {
    }

    public record MissingGuardian(int memberId, int memberNumber, String name) {
    }

    public record PendingReclassification(int memberId, int memberNumber, String name, String category, int age) {
    }

    /** {@code GET /api/billing-periods/{year}/{month}/preview} (US-43). */
    public record Preview(BillingPeriodResponse period, Summary membership, Summary activity,
                          List<ConceptLine> concepts, long zeroPriceCount, long alreadyIssuedCount,
                          List<MissingConcept> missingPrice, List<MissingConcept> missingAccount,
                          List<MissingGuardian> minorsWithoutGuardian,
                          List<PendingReclassification> pendingReclassification, boolean readyToGenerate) {
    }

    public record Summary(long count, BigDecimal total) {
    }

    public record ConceptLine(int conceptId, String conceptName, ChargeType chargeType, long count,
                              BigDecimal unitAmount, BigDecimal total) {
    }
}
