package ar.org.centroblancoynegro.gestion.reports;

import ar.org.centroblancoynegro.gestion.reports.IncomeExpenseDtos.IncomeExpenseReport;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Ingresos y egresos por cuenta (US-107): contador, secretaría y administrador
 * ({@code SecurityConfig}).
 */
@RestController
@RequestMapping(IncomeExpenseController.PATH)
public class IncomeExpenseController {

    public static final String PATH = "/api/reports/income-expense";

    private final IncomeExpenseService service;

    public IncomeExpenseController(IncomeExpenseService service) {
        this.service = service;
    }

    /** Sin fechas, el mes en curso. {@code accountIds}: varios separados por comas; sin ninguno, todas. */
    @GetMapping
    public IncomeExpenseReport report(@RequestParam(required = false) String from,
                                      @RequestParam(required = false) String to,
                                      @RequestParam(required = false) List<Integer> accountIds) {
        return service.report(from, to, accountIds);
    }
}
