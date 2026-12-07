package ar.org.centroblancoynegro.gestion.disciplinegroups;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.util.List;

/** Cuerpos de pedido y respuesta de {@code /api/discipline-groups}. */
public final class DisciplineGroupDtos {

    private DisciplineGroupDtos() {
    }

    public record DisciplineSummary(
            Integer id,
            String name,
            String icon,
            String colorHex,
            @JsonProperty("isActive") boolean isActive) {
    }

    /** @param id el del profesor, no el de la persona */
    public record TeacherSummary(Integer id, String firstName, String lastName) {
    }

    /**
     * @param gender            {@code null} si no está definido
     * @param capacity          {@code null} si no tiene límite
     * @param activeEnrollments sin las que ya terminaron
     * @param headTeacher       {@code null} si no tiene profesor principal
     */
    public record DisciplineGroupListItem(
            Integer id,
            String name,
            DisciplineSummary discipline,
            Integer minAge,
            Integer maxAge,
            GroupGender gender,
            Integer capacity,
            long activeEnrollments,
            @JsonProperty("isActive") boolean isActive,
            TeacherSummary headTeacher) {
    }

    /**
     * @param price         precio inicial del concepto general; {@code null}: sin precio. Cero: sin arancel
     * @param billingMonths del 1 al 12, sin repetir; al menos uno
     */
    public record CreateDisciplineGroupRequest(
            Integer disciplineId,
            String name,
            Integer minAge,
            Integer maxAge,
            GroupGender gender,
            Integer capacity,
            Integer incomeAccountId,
            BigDecimal price,
            List<Integer> billingMonths) {
    }

    /** La disciplina, los meses, los conceptos y los precios no se editan con el grupo. */
    public record UpdateDisciplineGroupRequest(
            String name,
            Integer minAge,
            Integer maxAge,
            GroupGender gender,
            Integer capacity,
            Integer incomeAccountId) {
    }

    public record DisciplineReference(Integer id, String name, @JsonProperty("isActive") boolean isActive) {
    }

    public record AccountSummary(Integer id, String numberCode, String name) {
    }

    /**
     * @param gender            {@code null} si no está definido
     * @param capacity          {@code null} si no tiene límite
     * @param incomeAccount     {@code null} si no tiene cuenta
     * @param billingMonths     de menor a mayor
     * @param activeEnrollments sin las que ya terminaron
     */
    public record DisciplineGroupResponse(
            Integer id,
            DisciplineReference discipline,
            String name,
            Integer minAge,
            Integer maxAge,
            GroupGender gender,
            Integer capacity,
            @JsonProperty("isActive") boolean isActive,
            AccountSummary incomeAccount,
            List<Integer> billingMonths,
            long activeEnrollments) {
    }
}
