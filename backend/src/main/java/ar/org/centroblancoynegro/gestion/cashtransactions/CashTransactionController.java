package ar.org.centroblancoynegro.gestion.cashtransactions;

import ar.org.centroblancoynegro.gestion.auth.AuthenticatedUser;
import ar.org.centroblancoynegro.gestion.cashtransactions.CashTransactionDtos.CreateRequest;
import ar.org.centroblancoynegro.gestion.cashtransactions.CashTransactionDtos.CreatedTransaction;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;

@RestController
@RequestMapping(CashTransactionController.PATH)
public class CashTransactionController {

    public static final String PATH = "/api/cash-transactions";

    private final CashTransactionService service;

    public CashTransactionController(CashTransactionService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<CreatedTransaction> create(@RequestBody CreateRequest request,
                                                      @AuthenticationPrincipal AuthenticatedUser user) {
        CreatedTransaction created = service.create(request, user);
        return ResponseEntity.created(URI.create(PATH + "/" + created.id())).body(created);
    }
}
