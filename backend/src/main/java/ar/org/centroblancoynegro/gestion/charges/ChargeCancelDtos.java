package ar.org.centroblancoynegro.gestion.charges;

import java.time.LocalDate;

/** Pedido y respuesta de {@code POST /api/charges/{id}/cancel} (US-46). */
public final class ChargeCancelDtos {

    private ChargeCancelDtos() {
    }

    /** @param reason obligatorio; solo espacios cuenta como vacío */
    public record CancelChargeRequest(String reason) {
    }

    public record CancelledChargeResponse(Long id, ChargeStatus status, LocalDate cancelledOn,
                                          String cancelledReason) {
    }
}
