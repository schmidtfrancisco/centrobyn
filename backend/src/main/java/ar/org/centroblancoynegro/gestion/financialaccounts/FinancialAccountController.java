package ar.org.centroblancoynegro.gestion.financialaccounts;

import ar.org.centroblancoynegro.gestion.financialaccounts.FinancialAccountDtos.FinancialAccountRequest;
import ar.org.centroblancoynegro.gestion.financialaccounts.FinancialAccountDtos.FinancialAccountResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;

/**
 * Cuentas financieras (US-67). Quién puede usar cada endpoint está en
 * {@code SecurityConfig}: ver, administrador, contador y secretaría; el resto,
 * administrador y contador.
 */
@RestController
@RequestMapping(FinancialAccountController.PATH)
public class FinancialAccountController {

    public static final String PATH = "/api/financial-accounts";

    private final FinancialAccountService service;

    public FinancialAccountController(FinancialAccountService service) {
        this.service = service;
    }

    @GetMapping
    public List<FinancialAccountResponse> findAll() {
        return service.findAll();
    }

    @PostMapping
    public ResponseEntity<FinancialAccountResponse> create(@RequestBody FinancialAccountRequest request) {
        FinancialAccountResponse created = service.create(request);
        return ResponseEntity.created(URI.create(PATH + "/" + created.id())).body(created);
    }

    @PutMapping("/{id}")
    public FinancialAccountResponse update(@PathVariable Integer id, @RequestBody FinancialAccountRequest request) {
        return service.update(id, request);
    }

    @PostMapping("/{id}/deactivate")
    public ResponseEntity<Void> deactivate(@PathVariable Integer id) {
        service.deactivate(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/reactivate")
    public ResponseEntity<Void> reactivate(@PathVariable Integer id) {
        service.reactivate(id);
        return ResponseEntity.noContent().build();
    }
}
