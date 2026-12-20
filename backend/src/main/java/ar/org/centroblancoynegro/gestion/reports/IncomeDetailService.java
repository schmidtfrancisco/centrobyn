package ar.org.centroblancoynegro.gestion.reports;

import ar.org.centroblancoynegro.gestion.reports.IncomeDetailDtos.IncomeDetailReport;
import ar.org.centroblancoynegro.gestion.reports.IncomeDetailRepository.Filter;
import ar.org.centroblancoynegro.gestion.reports.IncomeDetailRepository.Totals;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiExceptionHandler;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Los ingresos de un período línea por línea (US-108), por lo percibido. No escribe nada. */
@Service
public class IncomeDetailService {

    public static final int DEFAULT_PAGE_SIZE = 25;
    private static final Set<Integer> PAGE_SIZES = Set.of(25, 50, 100);

    private final IncomeDetailRepository lines;
    private final Clock clock;

    public IncomeDetailService(IncomeDetailRepository lines, Clock clock) {
        this.lines = lines;
        this.clock = clock;
    }

    /**
     * Las dos consultas, en la misma transacción de solo lectura, ven los mismos datos.
     *
     * @param from                {@code AAAA-MM-DD}; {@code null}, el primer día del mes en curso
     * @param to                  {@code AAAA-MM-DD}; {@code null}, el último día del mes en curso
     * @param accountIds          {@code null} o vacía, todas las cuentas del plan
     * @param financialAccountIds {@code null} o vacía, todas las cuentas financieras
     * @param page                empieza en 0; una después de la última viene vacía, con sus totales
     */
    @Transactional(readOnly = true)
    public IncomeDetailReport report(String from, String to, List<Integer> accountIds,
                                     List<Integer> financialAccountIds, int page, int size) {
        ReportPeriod period = ReportPeriod.of(from, to, clock);
        Set<Integer> accounts = distinct(accountIds);
        Set<Integer> financialAccounts = distinct(financialAccountIds);

        List<String> fields = new ArrayList<>();
        period.validate(fields);
        // Un valor vacío entre comas ("1,,2") llega como null.
        if (accounts.contains(null)) {
            fields.add("accountIds");
        }
        if (financialAccounts.contains(null)) {
            fields.add("financialAccountIds");
        }
        if (page < 0) {
            fields.add("page");
        }
        if (!PAGE_SIZES.contains(size)) {
            fields.add("size");
        }
        if (!fields.isEmpty()) {
            throw new ApiException(ApiExceptionHandler.validationError(fields));
        }

        Filter filter = new Filter(period.from(), period.to(), accounts, financialAccounts);
        Totals totals = lines.totals(filter);
        return new IncomeDetailReport(period.from(), period.to(), lines.find(filter, page, size), page, size,
                totals.count(), totals.amount());
    }

    private static Set<Integer> distinct(List<Integer> ids) {
        return ids == null ? new LinkedHashSet<>() : new LinkedHashSet<>(ids);
    }
}
