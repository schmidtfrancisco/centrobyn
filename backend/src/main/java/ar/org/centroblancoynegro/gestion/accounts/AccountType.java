package ar.org.centroblancoynegro.gestion.accounts;

/**
 * Tipo de cuenta del plan. Coincide con el enum {@code account_type} de la
 * base, con los mismos nombres y en el mismo orden.
 */
public enum AccountType {
    ASSET,
    LIABILITY,
    EQUITY,
    INCOME,
    EXPENSE
}
