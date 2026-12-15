package ar.org.centroblancoynegro.gestion.billableconcepts;

import ar.org.centroblancoynegro.gestion.billableconcepts.BillableConceptDtos.ConceptResponse;
import ar.org.centroblancoynegro.gestion.billableconcepts.BillableConceptDtos.CreateConceptRequest;
import ar.org.centroblancoynegro.gestion.billableconcepts.BillableConceptDtos.UpdateConceptRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;

/**
 * Catálogo de conceptos cobrables (US-79). Lo ve cualquier usuario con sesión,
 * porque otras pantallas eligen conceptos (US-99 elige el de inscripción); lo
 * administran la secretaría y el administrador ({@code SecurityConfig}).
 */
@RestController
@RequestMapping(BillableConceptController.PATH)
public class BillableConceptController {

    public static final String PATH = "/api/billable-concepts";

    private final BillableConceptService service;

    public BillableConceptController(BillableConceptService service) {
        this.service = service;
    }

    /**
     * Activos e inactivos, con su precio vigente hoy en Argentina. Los filtros son opcionales.
     * {@code memberId} no filtra: señala la tarifa que se le aplicaría a ese socio (US-29).
     */
    @GetMapping
    public List<ConceptResponse> find(@RequestParam(required = false) ChargeType type,
                                      @RequestParam(required = false) Integer disciplineId,
                                      @RequestParam(required = false) Integer disciplineGroupId,
                                      @RequestParam(required = false) Integer memberId) {
        return service.find(type, disciplineId, disciplineGroupId, memberId);
    }

    @PostMapping
    public ResponseEntity<ConceptResponse> create(@RequestBody CreateConceptRequest request) {
        ConceptResponse created = service.create(request);
        return ResponseEntity.created(URI.create(PATH + "/" + created.id())).body(created);
    }

    @PutMapping("/{id}")
    public ConceptResponse update(@PathVariable Integer id, @RequestBody UpdateConceptRequest request) {
        return service.update(id, request);
    }

    @PostMapping("/{id}/make-default")
    public ConceptResponse makeDefault(@PathVariable Integer id) {
        return service.makeDefault(id);
    }

    @PostMapping("/{id}/deactivate")
    public ConceptResponse deactivate(@PathVariable Integer id) {
        return service.deactivate(id);
    }

    @PostMapping("/{id}/reactivate")
    public ConceptResponse reactivate(@PathVariable Integer id) {
        return service.reactivate(id);
    }
}
