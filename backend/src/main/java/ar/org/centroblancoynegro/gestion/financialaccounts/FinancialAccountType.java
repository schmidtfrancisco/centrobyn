package ar.org.centroblancoynegro.gestion.financialaccounts;

/**
 * Tipo de cuenta financiera. Coincide con el enum {@code financial_account_type}
 * de la base, con los mismos nombres y en el mismo orden.
 */
public enum FinancialAccountType {
    CASH,
    BANK,
    WALLET,
    /** Cheques en cartera. */
    CHECKS,
    /** Cobranza a rendir: una por cobrador. */
    TO_SETTLE
}
