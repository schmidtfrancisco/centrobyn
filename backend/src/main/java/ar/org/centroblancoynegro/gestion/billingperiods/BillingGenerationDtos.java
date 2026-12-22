package ar.org.centroblancoynegro.gestion.billingperiods;

import java.math.BigDecimal;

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
}
