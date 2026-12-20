package ar.org.centroblancoynegro.gestion.reports;

import ar.org.centroblancoynegro.gestion.reports.AccountStatementDtos.AccountStatement;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Resumen de una cuenta financiera (US-109): contador, secretaría y administrador
 * ({@code SecurityConfig}).
 */
@RestController
@RequestMapping(AccountStatementController.PATH)
public class AccountStatementController {

    public static final String PATH = "/api/reports/financial-account-statement";

    private final AccountStatementService service;

    public AccountStatementController(AccountStatementService service) {
        this.service = service;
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
}
