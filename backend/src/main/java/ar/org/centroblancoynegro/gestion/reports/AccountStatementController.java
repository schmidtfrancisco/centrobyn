package ar.org.centroblancoynegro.gestion.reports;

import ar.org.centroblancoynegro.gestion.auth.AuthenticatedUser;
import ar.org.centroblancoynegro.gestion.reports.AccountStatementDtos.AccountStatement;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Resumen de una cuenta financiera (US-109): contador, secretaría y administrador
 * ({@code SecurityConfig}).
 */
@RestController
@RequestMapping(AccountStatementController.PATH)
public class AccountStatementController {

    public static final String PATH = "/api/reports/financial-account-statement";

    private final AccountStatementService service;
    private final AccountStatementExportService exports;

    public AccountStatementController(AccountStatementService service, AccountStatementExportService exports) {
        this.service = service;
        this.exports = exports;
    }

    /** Sin fechas, el mes en curso. {@code page} empieza en 0; {@code size} es 25, 50 o 100. */
    @GetMapping
    public AccountStatement report(@RequestParam(required = false) Integer financialAccountId,
                                   @RequestParam(required = false) String from,
                                   @RequestParam(required = false) String to,
                                   @RequestParam(defaultValue = "0") int page,
                                   @RequestParam(defaultValue = "" + AccountStatementService.DEFAULT_PAGE_SIZE)
                                   int size) {
        return service.report(financialAccountId, from, to, page, size);
    }

    /**
     * El resumen completo de una o varias cuentas como archivo (US-110): uno por cuenta,
     * en el orden de {@code financialAccountIds} (varios separados por comas, al menos
     * uno). {@code format}: pdf o xlsx. Sin fechas, el mes en curso.
     */
    @GetMapping("/export")
    public ResponseEntity<byte[]> export(@RequestParam(required = false) String format,
                                         @RequestParam(required = false) String from,
                                         @RequestParam(required = false) String to,
                                         @RequestParam(required = false) List<Integer> financialAccountIds,
                                         @AuthenticationPrincipal AuthenticatedUser currentUser) {
        return exports.export(format, from, to, financialAccountIds, currentUser).toResponse();
    }
}
