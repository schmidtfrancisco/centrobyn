package ar.org.centroblancoynegro.gestion.billableconcepts;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping(ConceptPriceController.PATH)
public class ConceptPriceController {

    public static final String PATH = BillableConceptController.PATH + "/{id}/prices";

    private final ConceptPriceService service;

    public ConceptPriceController(ConceptPriceService service) {
        this.service = service;
    }

    @GetMapping
    public History history(@PathVariable int id) {
        return service.history(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Item create(@PathVariable int id, @RequestBody(required = false) Request request) {
        return service.save(id, null, request);
    }

    @PutMapping("/{priceId}")
    public Item update(@PathVariable int id, @PathVariable int priceId,
                       @RequestBody(required = false) Request request) {
        return service.save(id, priceId, request);
    }

    @DeleteMapping("/{priceId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable int id, @PathVariable int priceId) {
        service.delete(id, priceId);
    }

    public record Request(BigDecimal amount, LocalDate validFrom) {}

    public record Concept(int id, String name, boolean isActive, BigDecimal suggestedPrice) {}

    public record Item(int id, BigDecimal amount, LocalDate validFrom, boolean isCurrent, boolean editable) {}

    public record History(Concept concept, List<Item> items) {}
}
