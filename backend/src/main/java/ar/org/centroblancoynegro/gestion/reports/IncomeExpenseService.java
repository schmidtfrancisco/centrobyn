package ar.org.centroblancoynegro.gestion.reports;

import ar.org.centroblancoynegro.gestion.config.ClockConfig;
import ar.org.centroblancoynegro.gestion.reports.IncomeExpenseDtos.AccountAmount;
import ar.org.centroblancoynegro.gestion.reports.IncomeExpenseDtos.IncomeExpenseReport;
import ar.org.centroblancoynegro.gestion.reports.IncomeExpenseRepository.DirectionAmount;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiExceptionHandler;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/** Ingresos y egresos por cuenta de un período (US-107), por lo percibido. No escribe nada. */
@Service
public class IncomeExpenseService {

    /** {@code AAAA-MM-DD}: {@link LocalDate#parse} acepta además años de más de cuatro cifras. */
    private static final Pattern DATE = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");

    private final IncomeExpenseRepository movements;
    private final Clock clock;

    public IncomeExpenseService(IncomeExpenseRepository movements, Clock clock) {
        this.movements = movements;
        this.clock = clock;
    }

    /**
     * @param from       {@code AAAA-MM-DD}; {@code null}, el primer día del mes en curso
     * @param to         {@code AAAA-MM-DD}; {@code null}, el último día del mes en curso
     * @param accountIds {@code null} o vacía, todas las cuentas
     */
    @Transactional(readOnly = true)
    public IncomeExpenseReport report(String from, String to, List<Integer> accountIds) {
        YearMonth month = YearMonth.now(clock.withZone(ClockConfig.CLUB_ZONE));
        LocalDate start = from == null ? month.atDay(1) : parse(from);
        LocalDate end = to == null ? month.atEndOfMonth() : parse(to);
        Set<Integer> accounts = accountIds == null ? Set.of() : new LinkedHashSet<>(accountIds);

        boolean inverted = start != null && end != null && start.isAfter(end);
        List<String> fields = new ArrayList<>();
        if (start == null || inverted) {
            fields.add("from");
        }
        if (end == null || inverted) {
            fields.add("to");
        }
        // Un valor vacío entre comas ("1,,2") llega como null.
        if (accounts.stream().anyMatch(id -> id == null)) {
            fields.add("accountIds");
        }
        if (!fields.isEmpty()) {
            throw new ApiException(ApiExceptionHandler.validationError(fields));
        }

        List<DirectionAmount> amounts = movements.find(start, end, accounts);
        List<AccountAmount> income = side(amounts, true);
        List<AccountAmount> expenses = side(amounts, false);
        BigDecimal totalIncome = total(income);
        BigDecimal totalExpenses = total(expenses);
        return new IncomeExpenseReport(start, end, income, expenses, totalIncome, totalExpenses,
                totalIncome.subtract(totalExpenses));
    }

    /** {@code null} si no es una fecha. */
    private static LocalDate parse(String date) {
        if (!DATE.matcher(date).matches()) {
            return null;
        }
        try {
            return LocalDate.parse(date);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static List<AccountAmount> side(List<DirectionAmount> amounts, boolean income) {
        return amounts.stream().filter(amount -> amount.income() == income).map(DirectionAmount::item).toList();
    }

    private static BigDecimal total(List<AccountAmount> items) {
        return items.stream().map(AccountAmount::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
