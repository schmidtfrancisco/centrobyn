package ar.org.centroblancoynegro.gestion.paymentmethods;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Medios de pago para cobros y movimientos de tesorería. */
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
