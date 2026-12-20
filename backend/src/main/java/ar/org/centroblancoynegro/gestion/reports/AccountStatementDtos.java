package ar.org.centroblancoynegro.gestion.reports;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Respuesta de {@code GET /api/reports/financial-account-statement} (US-109). */
public final class AccountStatementDtos {

    private AccountStatementDtos() {
    }

    public record StatementAccount(Integer id, String name, boolean isActive) {
    }

    public record CounterpartAccount(Integer id, String name) {
    }

    /**
     * Una línea del resumen: un recibo, un gasto, un ingreso vario, una punta de
     * transferencia o el saldo de arranque. Trae {@code amountIn} o {@code amountOut},
     * nunca los dos.
     *
     * @param detail             «Cobro a socios», la descripción, «Transferencia» o «Saldo de arranque»
     * @param reference          el recibo o el comprobante del proveedor; {@code null} si no tiene
     * @param counterpartAccount la otra cuenta de una transferencia; {@code null} en el resto
     * @param balance            el saldo después de la línea, calculado sobre todo el período
     */
    public record StatementLine(LocalDate date, String detail, String reference,
                                CounterpartAccount counterpartAccount, BigDecimal amountIn, BigDecimal amountOut,
                                BigDecimal balance) {
    }

    /**
     * @param openingBalance el saldo al cierre del día anterior a {@code from}
     * @param closingBalance el saldo al cierre de {@code to}
     * @param items          la página pedida, de la más antigua a la más reciente
     * @param total          cuántas líneas tiene el período, en todas las páginas
     */
    public record AccountStatement(LocalDate from, LocalDate to, StatementAccount financialAccount,
                                   BigDecimal openingBalance, BigDecimal totalIn, BigDecimal totalOut,
                                   BigDecimal closingBalance, List<StatementLine> items, int page, int size,
                                   long total) {
    }
}
