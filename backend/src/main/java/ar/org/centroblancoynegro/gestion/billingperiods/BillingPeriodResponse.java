package ar.org.centroblancoynegro.gestion.billingperiods;

import java.time.LocalDate;
import java.time.OffsetDateTime;

/** Un período de {@code GET /api/billing-periods}. */
public record BillingPeriodResponse(Integer id, int year, int month, LocalDate dueDate,
                                    BillingPeriodStatus status, OffsetDateTime generatedAt) {
}
