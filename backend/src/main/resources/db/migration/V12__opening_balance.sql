-- =====================================================================
--  V11 - Saldo de arranque de las cuentas financieras
--  Depende de V6 (financial_accounts).
-- =====================================================================

ALTER TABLE financial_accounts
    ADD COLUMN opening_balance  DECIMAL(12,2)  NOT NULL DEFAULT 0,
    ADD COLUMN opening_date     DATE;

-- Un saldo de arranque distinto de cero necesita su fecha.
ALTER TABLE financial_accounts
    ADD CONSTRAINT ck_fa_opening
        CHECK (opening_balance = 0 OR opening_date IS NOT NULL);