-- =====================================================================
--  V13 - Cargos que cubría cada pago anulado
--  Depende de V6 (payments) y V7 (charges).
--
--  Al anular un pago, sus cargos vuelven a pendiente y charges.payment_id
--  queda en nulo. Esta tabla conserva qué cargos cubría y por qué importe,
--  para que el recibo anulado siga diciendo qué era.
-- =====================================================================

CREATE TABLE cancelled_payment_charges (
  payment_id  BIGINT         NOT NULL,
  charge_id   BIGINT         NOT NULL,
  amount      DECIMAL(12,2)  NOT NULL,

  CONSTRAINT pk_cancelled_payment_charges PRIMARY KEY (payment_id, charge_id),
  CONSTRAINT fk_cpc_payment FOREIGN KEY (payment_id) REFERENCES payments (id),
  CONSTRAINT fk_cpc_charge  FOREIGN KEY (charge_id)  REFERENCES charges (id),

  CONSTRAINT ck_cpc_amount CHECK (amount >= 0)
);

-- Los pagos anulados en los que estuvo un cargo (un cargo puede pagarse,
-- anularse el pago y volver a pagarse varias veces).
CREATE INDEX ix_cpc_charge ON cancelled_payment_charges (charge_id);