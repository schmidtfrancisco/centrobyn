package ar.org.centroblancoynegro.gestion.charges;

import ar.org.centroblancoynegro.gestion.charges.ChargeCancelDtos.CancelChargeRequest;
import ar.org.centroblancoynegro.gestion.charges.ChargeCancelDtos.CancelledChargeResponse;
import ar.org.centroblancoynegro.gestion.charges.ChargeListDtos.ChargePage;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Los cargos emitidos: verlos y buscarlos (US-45), que también puede el contador, y
 * anularlos (US-46), solo secretaría y administrador ({@code SecurityConfig}).
 */
@RestController
@RequestMapping(ChargeController.PATH)
public class ChargeController {

    public static final String PATH = "/api/charges";

    private final ChargeCancelService service;
    private final ChargeListService list;

    public ChargeController(ChargeCancelService service, ChargeListService list) {
        this.service = service;
        this.list = list;
    }

    /**
     * Agrupados por concepto y, en cada agrupación, por apellido y nombre del socio.
     * {@code periodIds}, {@code statuses} y {@code conceptIds}: varios separados por
     * comas; sin {@code periodIds}, el mes actual. {@code page} empieza en 0.
     */
    @GetMapping
    public ChargePage find(@RequestParam(required = false) String search,
                           @RequestParam(required = false) List<Integer> periodIds,
                           @RequestParam(required = false) List<ChargeStatus> statuses,
                           @RequestParam(required = false) List<Integer> conceptIds,
                           @RequestParam(required = false) Integer disciplineId,
                           @RequestParam(required = false) Integer categoryId,
                           @RequestParam(defaultValue = "0") int page,
                           @RequestParam(defaultValue = "" + ChargeListService.DEFAULT_PAGE_SIZE) int size) {
        return list.find(search, periodIds, statuses, conceptIds, disciplineId, categoryId, page, size);
    }

    @PostMapping("/{id}/cancel")
    public CancelledChargeResponse cancel(@PathVariable Long id, @RequestBody CancelChargeRequest request) {
        return service.cancel(id, request);
    }
}
