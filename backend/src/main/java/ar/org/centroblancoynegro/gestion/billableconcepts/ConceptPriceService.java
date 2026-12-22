package ar.org.centroblancoynegro.gestion.billableconcepts;

import ar.org.centroblancoynegro.gestion.billableconcepts.ConceptPriceController.Concept;
import ar.org.centroblancoynegro.gestion.billableconcepts.ConceptPriceController.History;
import ar.org.centroblancoynegro.gestion.billableconcepts.ConceptPriceController.Item;
import ar.org.centroblancoynegro.gestion.billableconcepts.ConceptPriceController.Request;
import ar.org.centroblancoynegro.gestion.billableconcepts.ConceptPriceRepository.Price;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiExceptionHandler;
import ar.org.centroblancoynegro.gestion.web.ApiProblem;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static ar.org.centroblancoynegro.gestion.config.ClockConfig.CLUB_ZONE;

@Service
public class ConceptPriceService {

    private static final BigDecimal MAX_AMOUNT = new BigDecimal("9999999999.99");

    private final BillableConceptRepository concepts;
    private final BillableConceptQueryRepository queries;
    private final ConceptPriceRepository prices;
    private final Clock clock;

    ConceptPriceService(BillableConceptRepository concepts, BillableConceptQueryRepository queries,
                        ConceptPriceRepository prices, Clock clock) {
        this.concepts = concepts;
        this.queries = queries;
        this.prices = prices;
        this.clock = clock.withZone(CLUB_ZONE);
    }

    @Transactional(readOnly = true)
    public History history(int conceptId) {
        LocalDate today = LocalDate.now(clock);
        Concept concept = queries.findPriceConcept(conceptId, today).orElseThrow(ConceptPriceService::notFound);
        List<Price> history = prices.history(conceptId);
        Integer currentId = history.stream().filter(price -> !price.validFrom().isAfter(today))
                .findFirst().map(Price::id).orElse(null);
        return new History(concept, history.stream().map(price -> item(price, today, currentId)).toList());
    }

    @Transactional
    public Item save(int conceptId, Integer priceId, Request request) {
        requireActiveConcept(conceptId);
        OffsetDateTime now = OffsetDateTime.now(clock);
        LocalDate today = now.toLocalDate();
        if (priceId != null) {
            requireEditablePrice(conceptId, priceId, today);
        }
        validate(request, today);
        prices.onDate(conceptId, request.validFrom())
                .filter(existing -> !Objects.equals(existing.id(), priceId))
                .ifPresent(existing -> {
                    throw new ApiException(new ApiProblem(409, "Ya hay un precio con esa fecha de vigencia",
                            "DUPLICATE_PRICE_DATE", Map.of("amount", existing.amount())));
                });
        Price saved = priceId == null
                ? prices.insert(conceptId, request.amount(), request.validFrom(), now)
                : prices.update(conceptId, priceId, request.amount(), request.validFrom());
        return item(saved, today, prices.currentId(conceptId, today).orElse(null));
    }

    @Transactional
    public void delete(int conceptId, int priceId) {
        requireActiveConcept(conceptId);
        requireEditablePrice(conceptId, priceId, LocalDate.now(clock));
        prices.delete(conceptId, priceId);
    }

    private void requireActiveConcept(int conceptId) {
        // El mismo bloqueo que usa la desactivación también serializa las escrituras de precios.
        BillableConcept concept = concepts.findByIdForUpdate(conceptId).orElseThrow(ConceptPriceService::notFound);
        if (!concept.isActive()) {
            throw new ApiException(ApiProblem.of(409, "El concepto está desactivado", "CONCEPT_INACTIVE"));
        }
    }

    private void requireEditablePrice(int conceptId, int priceId, LocalDate today) {
        Price price = prices.find(conceptId, priceId).orElseThrow(
                () -> new ApiException(ApiProblem.of(404, "El precio no existe", "PRICE_NOT_FOUND")));
        if (!createdToday(price, today)) {
            throw new ApiException(ApiProblem.of(409, "El precio se cargó en un día anterior", "PRICE_NOT_EDITABLE"));
        }
    }

    private static void validate(Request request, LocalDate today) {
        BigDecimal amount = request == null ? null : request.amount();
        LocalDate validFrom = request == null ? null : request.validFrom();
        List<String> fields = new ArrayList<>();
        if (amount == null || amount.signum() < 0 || amount.compareTo(MAX_AMOUNT) > 0
                || amount.stripTrailingZeros().scale() > 2) {
            fields.add("amount");
        }
        if (validFrom == null || validFrom.isAfter(today) || validFrom.getYear() < 1) {
            fields.add("validFrom");
        }
        if (!fields.isEmpty()) {
            throw new ApiException(ApiExceptionHandler.validationError(fields));
        }
    }

    private static Item item(Price price, LocalDate today, Integer currentId) {
        return new Item(price.id(), price.amount(), price.validFrom(),
                Objects.equals(price.id(), currentId), createdToday(price, today));
    }

    private static boolean createdToday(Price price, LocalDate today) {
        return price.createdAt().atZoneSameInstant(CLUB_ZONE).toLocalDate().equals(today);
    }

    private static ApiException notFound() {
        return new ApiException(ApiProblem.of(404, "El concepto no existe", "CONCEPT_NOT_FOUND"));
    }
}
