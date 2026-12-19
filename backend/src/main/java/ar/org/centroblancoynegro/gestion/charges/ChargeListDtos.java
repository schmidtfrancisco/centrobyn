package ar.org.centroblancoynegro.gestion.charges;

import ar.org.centroblancoynegro.gestion.billableconcepts.BillableConceptDtos.CategoryReference;
import ar.org.centroblancoynegro.gestion.billableconcepts.BillableConceptDtos.DisciplineReference;
import ar.org.centroblancoynegro.gestion.billableconcepts.ChargeType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Respuesta de {@code GET /api/charges} (US-45). */
public final class ChargeListDtos {

    private ChargeListDtos() {
    }

    public record ListedPeriod(Integer id, int year, int month) {
    }

    /** @param category la actual del socio, no la que tenía al emitirse el cargo */
    public record ListedMember(Integer id, int memberNumber, String firstName, String lastName,
                               CategoryReference category) {
    }

    /** A nombre de quién quedó el cargo al emitirse. {@code id} es el de la persona. */
    public record ListedBilledTo(Integer id, String firstName, String lastName) {
    }

    public record ListedConcept(Integer id, ChargeType chargeType, String fullName) {
    }

    /**
     * La agrupación de un cargo.
     *
     * @param discipline solo en las actividades; si no, {@code null}
     */
    public record ChargeGroup(ChargeType chargeType, DisciplineReference discipline) {
    }

    /**
     * @param dueDate         el vencimiento efectivo: el propio del cargo o, si no tiene, el del período
     * @param issuedOn        el día en que se emitió, en la zona del club
     * @param cancelledOn     y {@code cancelledReason}, solo en los anulados
     * @param inDebit         está en un lote de débito presentado y sin respuesta: no se puede anular
     */
    public record ListedCharge(Long id, String description, BigDecimal amount, ChargeStatus status,
                               LocalDate dueDate, boolean hasOwnDueDate, LocalDate issuedOn,
                               LocalDate cancelledOn, String cancelledReason, boolean inDebit,
                               ListedPeriod period, ListedMember member, ListedBilledTo billedTo,
                               ListedConcept concept, ChargeGroup group) {
    }

    /**
     * El desglose de una agrupación, sobre todos los cargos que cumplen los filtros.
     * Los anulados no cuentan ni suman: una agrupación que solo tiene anulados va en cero.
     */
    public record GroupTotal(ChargeType chargeType, DisciplineReference discipline, long count,
                             BigDecimal totalAmount) {
    }

    /**
     * Una página del listado. {@code page} empieza en 0.
     *
     * @param total       cuántos cargos cumplen los filtros, anulados incluidos: es lo que se pagina
     * @param totalAmount lo que suman, sin los anulados
     */
    public record ChargePage(List<ListedCharge> items, List<GroupTotal> groups, int page, int size, long total,
                             BigDecimal totalAmount) {
    }
}
