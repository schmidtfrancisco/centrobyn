package ar.org.centroblancoynegro.gestion.billingperiods;

/** Estado de un período de facturación ({@code billing_period_status} en la base). */
public enum BillingPeriodStatus {
    /** Existe, pero todavía no se corrió la generación mensual. */
    OPEN,
    /** Ya se corrió la generación mensual. */
    GENERATED
}
