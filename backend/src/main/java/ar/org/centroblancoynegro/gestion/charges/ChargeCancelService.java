package ar.org.centroblancoynegro.gestion.charges;

import ar.org.centroblancoynegro.gestion.charges.ChargeCancelDtos.CancelChargeRequest;
import ar.org.centroblancoynegro.gestion.charges.ChargeCancelDtos.CancelledChargeResponse;
import ar.org.centroblancoynegro.gestion.charges.ChargeCancelRepository.LockedCharge;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiExceptionHandler;
import ar.org.centroblancoynegro.gestion.web.ApiProblem;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Anular un cargo pendiente (US-46): deja de ser deuda, con la fecha de hoy y el
 * motivo. Los otros cargos, el período y el concepto quedan como están, y no se
 * registra ningún movimiento de dinero. Un cargo pagado se libera anulando su pago.
 */
@Service
public class ChargeCancelService {

    /** Lo que entra en {@code charges.cancelled_reason}. */
    static final int MAX_REASON_LENGTH = 250;

    private final ChargeCancelRepository charges;
    private final Clock clock;

    public ChargeCancelService(ChargeCancelRepository charges, Clock clock) {
        this.charges = charges;
        this.clock = clock;
    }

    /**
     * Se responde el primer error en este orden: motivo, existencia, que ya no esté
     * pendiente y que esté en débito. El estado va antes que el débito porque un
     * cargo pagado o anulado no se puede anular tampoco cuando el lote se procese.
     */
    @Transactional
    public CancelledChargeResponse cancel(Long id, CancelChargeRequest request) {
        String reason = request.reason() == null ? "" : request.reason().strip();
        if (reason.isEmpty() || reason.length() > MAX_REASON_LENGTH) {
            throw new ApiException(ApiExceptionHandler.validationError(List.of("reason")));
        }
        LockedCharge charge = charges.lock(id)
                .orElseThrow(() -> new ApiException(ApiProblem.of(404, "El cargo no existe", "CHARGE_NOT_FOUND")));
        if (charge.status() != ChargeStatus.PENDING) {
            throw new ApiException(new ApiProblem(409, "El cargo ya no está pendiente", "CHARGE_NOT_PENDING",
                    Map.of("status", charge.status())));
        }
        if (charge.inDebit()) {
            throw new ApiException(ApiProblem.of(409, "El cargo está en un lote de débito presentado",
                    "CHARGE_IN_DEBIT"));
        }

        LocalDate today = LocalDate.now(clock);
        charges.cancel(id, today, reason);
        return new CancelledChargeResponse(id, ChargeStatus.CANCELLED, today, reason);
    }
}
