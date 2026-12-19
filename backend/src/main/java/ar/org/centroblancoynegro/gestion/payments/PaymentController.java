package ar.org.centroblancoynegro.gestion.payments;

import ar.org.centroblancoynegro.gestion.auth.AuthenticatedUser;
import ar.org.centroblancoynegro.gestion.payments.PaymentDtos.PaymentRequest;
import ar.org.centroblancoynegro.gestion.payments.PaymentDtos.PaymentResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;

/** Cobro de los cargos de un socio (US-51), también con cheque (US-59). Solo secretaría y administrador ({@code SecurityConfig}). */
@RestController
@RequestMapping(PaymentController.PATH)
public class PaymentController {

    public static final String PATH = "/api/payments";

    private final PaymentService service;

    public PaymentController(PaymentService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<PaymentResponse> create(@RequestBody PaymentRequest request,
                                                  @AuthenticationPrincipal AuthenticatedUser currentUser) {
        PaymentResponse created = service.create(request, currentUser);
        return ResponseEntity.created(URI.create(PATH + "/" + created.id())).body(created);
    }
}
