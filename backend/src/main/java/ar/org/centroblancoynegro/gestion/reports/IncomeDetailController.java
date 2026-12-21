package ar.org.centroblancoynegro.gestion.reports;

import ar.org.centroblancoynegro.gestion.auth.AuthenticatedUser;
import ar.org.centroblancoynegro.gestion.reports.IncomeDetailDtos.IncomeDetailReport;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Ingresos detallados (US-108): contador, secretaría y administrador
 * ({@code SecurityConfig}).
 */
@RestController
@RequestMapping(IncomeDetailController.PATH)
public class IncomeDetailController {

    public static final String PATH = "/api/reports/income-detail";

    private final IncomeDetailService service;
    private final IncomeDetailExportService exports;

    public IncomeDetailController(IncomeDetailService service, IncomeDetailExportService exports) {
        this.service = service;
        this.exports = exports;
    }

    /**
     * Sin fechas, el mes en curso. {@code accountIds} y {@code financialAccountIds}: varios
     * separados por comas; sin ninguno, todas. {@code page} empieza en 0; {@code size} es 25, 50 o 100.
     */
    @GetMapping
    public IncomeDetailReport report(@RequestParam(required = false) String from,
                                     @RequestParam(required = false) String to,
                                     @RequestParam(required = false) List<Integer> accountIds,
                                     @RequestParam(required = false) List<Integer> financialAccountIds,
                                     @RequestParam(defaultValue = "0") int page,
                                     @RequestParam(defaultValue = "" + IncomeDetailService.DEFAULT_PAGE_SIZE)
                                     int size) {
        return service.report(from, to, accountIds, financialAccountIds, page, size);
    }

    /**
     * Todas las líneas, sin paginar, como archivo (US-110). {@code format}: pdf o xlsx;
     * los demás parámetros son los de {@link #report}.
     */
    @GetMapping("/export")
    public ResponseEntity<byte[]> export(@RequestParam(required = false) String format,
                                         @RequestParam(required = false) String from,
                                         @RequestParam(required = false) String to,
                                         @RequestParam(required = false) List<Integer> accountIds,
                                         @RequestParam(required = false) List<Integer> financialAccountIds,
                                         @AuthenticationPrincipal AuthenticatedUser currentUser) {
        return exports.export(format, from, to, accountIds, financialAccountIds, currentUser).toResponse();
    }
}
