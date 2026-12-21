package ar.org.centroblancoynegro.gestion.reports;

import ar.org.centroblancoynegro.gestion.auth.AuthenticatedUser;
import ar.org.centroblancoynegro.gestion.reports.IncomeExpenseDtos.IncomeExpenseReport;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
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
    private final IncomeExpenseExportService exports;

    public IncomeExpenseController(IncomeExpenseService service, IncomeExpenseExportService exports) {
        this.service = service;
        this.exports = exports;
    }

    /** Sin fechas, el mes en curso. {@code accountIds}: varios separados por comas; sin ninguno, todas. */
    @GetMapping
    public IncomeExpenseReport report(@RequestParam(required = false) String from,
                                      @RequestParam(required = false) String to,
                                      @RequestParam(required = false) List<Integer> accountIds) {
        return service.report(from, to, accountIds);
    }

    /**
     * El reporte completo como archivo (US-110). {@code format}: pdf o xlsx; los demás
     * parámetros son los de {@link #report}.
     */
    @GetMapping("/export")
    public ResponseEntity<byte[]> export(@RequestParam(required = false) String format,
                                         @RequestParam(required = false) String from,
                                         @RequestParam(required = false) String to,
                                         @RequestParam(required = false) List<Integer> accountIds,
                                         @AuthenticationPrincipal AuthenticatedUser currentUser) {
        return exports.export(format, from, to, accountIds, currentUser).toResponse();
    }
}
