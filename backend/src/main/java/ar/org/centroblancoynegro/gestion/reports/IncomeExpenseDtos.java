package ar.org.centroblancoynegro.gestion.reports;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Respuesta de {@code GET /api/reports/income-expense} (US-107). */
public final class IncomeExpenseDtos {

    private IncomeExpenseDtos() {
    }

    public record ReportAccount(Integer id, String numberCode, String name,
                                @JsonProperty("isActive") boolean isActive) {
    }

    public record AccountAmount(ReportAccount account, BigDecimal amount) {
    }

    /**
     * Las dos listas van por número de cuenta, solo con las que tuvieron movimientos.
     *
     * @param from   y {@code to}, el período que se usó, con las dos fechas incluidas
     * @param result recursos menos gastos; negativo si se gastó más de lo que entró
     */
    public record IncomeExpenseReport(LocalDate from, LocalDate to, List<AccountAmount> income,
                                      List<AccountAmount> expenses, BigDecimal totalIncome,
                                      BigDecimal totalExpenses, BigDecimal result) {
    }
}
