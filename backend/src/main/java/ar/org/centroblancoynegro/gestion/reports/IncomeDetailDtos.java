package ar.org.centroblancoynegro.gestion.reports;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Respuesta de {@code GET /api/reports/income-detail} (US-108). */
public final class IncomeDetailDtos {

    private IncomeDetailDtos() {
    }

    public record LineAccount(Integer id, String numberCode, String name) {
    }

    public record LineFinancialAccount(Integer id, String name) {
    }

    /**
     * Una línea: un cargo de un cobro o un ingreso vario. Sin el pagador ni el socio.
     *
     * @param concept       la descripción del cargo, que ya dice de qué mes es, o la del ingreso vario
     * @param receiptNumber {@code null} en un ingreso vario sin recibo
     */
    public record IncomeLine(LocalDate date, String concept, String receiptNumber, BigDecimal amount,
                             LineAccount account, LineFinancialAccount financialAccount) {
    }

    /**
     * @param from        y {@code to}, el período que se usó, con las dos fechas incluidas
     * @param items       la página pedida, de la más antigua a la más reciente y por recibo
     * @param total       cuántas líneas cumplen el filtro, en todas las páginas
     * @param totalAmount la suma de esas líneas, en todas las páginas
     */
    public record IncomeDetailReport(LocalDate from, LocalDate to, List<IncomeLine> items, int page, int size,
                                     long total, BigDecimal totalAmount) {
    }
}
