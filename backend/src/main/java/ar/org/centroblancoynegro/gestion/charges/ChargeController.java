package ar.org.centroblancoynegro.gestion.charges;

import ar.org.centroblancoynegro.gestion.charges.ChargeCancelDtos.CancelChargeRequest;
import ar.org.centroblancoynegro.gestion.charges.ChargeCancelDtos.CancelledChargeResponse;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Las acciones sobre un cargo ya emitido: anularlo (US-46). Solo secretaría y
 * administrador ({@code SecurityConfig}).
 */
@RestController
@RequestMapping(ChargeController.PATH)
public class ChargeController {

    public static final String PATH = "/api/charges";

    private final ChargeCancelService service;

    public ChargeController(ChargeCancelService service) {
        this.service = service;
    }

    @PostMapping("/{id}/cancel")
    public CancelledChargeResponse cancel(@PathVariable Long id, @RequestBody CancelChargeRequest request) {
        return service.cancel(id, request);
    }
}
