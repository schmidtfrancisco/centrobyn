package ar.org.centroblancoynegro.gestion.charges;

import ar.org.centroblancoynegro.gestion.charges.ChargeDtos.ChargeHistoryPage;
import ar.org.centroblancoynegro.gestion.charges.ChargeDtos.PendingChargesResponse;
import ar.org.centroblancoynegro.gestion.charges.ChargeIssueDtos.IssueRequest;
import ar.org.centroblancoynegro.gestion.charges.ChargeIssueDtos.IssuedCharge;
import ar.org.centroblancoynegro.gestion.charges.ChargeIssueDtos.PreviewResponse;
import ar.org.centroblancoynegro.gestion.members.MemberController;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/**
 * Los cargos de un socio en su ficha (US-47) y su emisión manual (US-48). Solo
 * secretaría y administrador, como todo {@code /api/members} ({@code SecurityConfig}).
 */
@RestController
@RequestMapping(MemberChargeController.PATH)
public class MemberChargeController {

    public static final String PATH = MemberController.PATH + "/{memberId}/charges";

    private final MemberChargeService service;
    private final ChargeIssueService issues;

    public MemberChargeController(MemberChargeService service, ChargeIssueService issues) {
        this.service = service;
        this.issues = issues;
    }

    /**
     * Todos los pendientes, del período más viejo al más reciente, con el total
     * adeudado. {@code paidOn}: la fecha del cobro, para sugerir el pagador (US-51);
     * sin ella, hoy.
     */
    @GetMapping("/pending")
    public PendingChargesResponse pending(@PathVariable Integer memberId,
                                          @RequestParam(required = false)
                                          @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate paidOn) {
        return service.pending(memberId, paidOn);
    }

    /** Pagados y anulados, de a 5. {@code direction}: asc o desc (por defecto). {@code page} empieza en 0. */
    @GetMapping("/history")
    public ChargeHistoryPage history(@PathVariable Integer memberId,
                                     @RequestParam(required = false) String direction,
                                     @RequestParam(defaultValue = "0") int page) {
        return service.history(memberId, direction, page);
    }

    /** Qué se le puede emitir en esos meses. {@code periods}: {@code AAAA-MM}, separados por comas. */
    @GetMapping("/preview")
    public PreviewResponse preview(@PathVariable Integer memberId,
                                   @RequestParam(required = false) List<String> periods) {
        return issues.preview(memberId, periods);
    }

    /** Emite los cargos elegidos de todos los meses, o ninguno. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public List<IssuedCharge> issue(@PathVariable Integer memberId, @RequestBody IssueRequest request) {
        return issues.issue(memberId, request);
    }
}
