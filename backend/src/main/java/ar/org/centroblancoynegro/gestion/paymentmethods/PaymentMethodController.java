package ar.org.centroblancoynegro.gestion.paymentmethods;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Medios de pago, para elegir con cuál se cobra (US-51). Secretaría y administrador ({@code SecurityConfig}). */
@RestController
@RequestMapping(PaymentMethodController.PATH)
public class PaymentMethodController {

    public static final String PATH = "/api/payment-methods";

    private final PaymentMethodRepository methods;

    public PaymentMethodController(PaymentMethodRepository methods) {
        this.methods = methods;
    }

    /** Todos, también los inactivos: la pantalla ofrece solo los activos. */
    @GetMapping
    public List<PaymentMethodResponse> findAll() {
        return methods.findAll();
    }
}
