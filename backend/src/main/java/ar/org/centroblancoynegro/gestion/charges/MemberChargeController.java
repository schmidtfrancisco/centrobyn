package ar.org.centroblancoynegro.gestion.charges;

import ar.org.centroblancoynegro.gestion.charges.ChargeDtos.ChargeHistoryPage;
import ar.org.centroblancoynegro.gestion.charges.ChargeDtos.PendingChargesResponse;
import ar.org.centroblancoynegro.gestion.members.MemberController;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Los cargos de un socio en su ficha (US-47). Solo secretaría y administrador,
 * como todo {@code /api/members} ({@code SecurityConfig}).
 */
@RestController
@RequestMapping(MemberChargeController.PATH)
public class MemberChargeController {

    public static final String PATH = MemberController.PATH + "/{memberId}/charges";

    private final MemberChargeService service;

    public MemberChargeController(MemberChargeService service) {
        this.service = service;
    }

    /** Todos los pendientes, del período más viejo al más reciente, con el total adeudado. */
    @GetMapping("/pending")
    public PendingChargesResponse pending(@PathVariable Integer memberId) {
        return service.pending(memberId);
    }

    /** Pagados y anulados, de a 5. {@code direction}: asc o desc (por defecto). {@code page} empieza en 0. */
    @GetMapping("/history")
    public ChargeHistoryPage history(@PathVariable Integer memberId,
                                     @RequestParam(required = false) String direction,
                                     @RequestParam(defaultValue = "0") int page) {
        return service.history(memberId, direction, page);
    }
}
