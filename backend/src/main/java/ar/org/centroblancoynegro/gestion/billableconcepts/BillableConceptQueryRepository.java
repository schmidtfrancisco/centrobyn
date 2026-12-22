package ar.org.centroblancoynegro.gestion.billableconcepts;

import ar.org.centroblancoynegro.gestion.billableconcepts.BillableConceptDtos.AccountReference;
import ar.org.centroblancoynegro.gestion.billableconcepts.BillableConceptDtos.CategoryReference;
import ar.org.centroblancoynegro.gestion.billableconcepts.BillableConceptDtos.ConceptResponse;
import ar.org.centroblancoynegro.gestion.billableconcepts.BillableConceptDtos.DisciplineReference;
import ar.org.centroblancoynegro.gestion.billableconcepts.BillableConceptDtos.GroupReference;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Lecturas del catálogo de conceptos cobrables. */
@Repository
public class BillableConceptQueryRepository {

    /**
     * Precio vigente: el último que no sea posterior a hoy. La cuenta es la
     * propia en los esporádicos, la del grupo en los de actividad y la de la
     * categoría en los de cuota societaria.
     */
    private static final String SELECT = """
            SELECT bc.id, bc.charge_type::text AS charge_type, bc.code, bc.name, bc.is_default, bc.is_active,
                   g.id AS group_id, g.name AS group_name,
                   d.id AS discipline_id, d.name AS discipline_name, d.suggested_fee_amount,
                   mc.id AS category_id, mc.name AS category_name,
                   a.id AS account_id, a.number_code AS account_number, a.name AS account_name,
                   (SELECT cp.amount FROM concept_prices cp
                    WHERE cp.concept_id = bc.id AND cp.valid_from <= ?
                    ORDER BY cp.valid_from DESC LIMIT 1) AS amount
            FROM billable_concepts bc
            LEFT JOIN discipline_groups g ON g.id = bc.discipline_group_id
            LEFT JOIN disciplines d ON d.id = g.discipline_id
            LEFT JOIN member_categories mc ON mc.id = bc.member_category_id
            LEFT JOIN accounts a ON a.id = CASE bc.charge_type
                                               WHEN 'OTHER' THEN bc.income_account_id
                                               WHEN 'ACTIVITY' THEN g.income_account_id
                                               ELSE mc.income_account_id
                                           END
            WHERE true
            """;

    private static final RowMapper<ConceptResponse> CONCEPT = (rs, row) -> {
        String name = rs.getString("name");
        Integer groupId = rs.getObject("group_id", Integer.class);
        GroupReference group = groupId == null ? null : new GroupReference(groupId, rs.getString("group_name"),
                new DisciplineReference(rs.getInt("discipline_id"), rs.getString("discipline_name")));
        Integer categoryId = rs.getObject("category_id", Integer.class);
        CategoryReference category = categoryId == null ? null
                : new CategoryReference(categoryId, rs.getString("category_name"));
        Integer accountId = rs.getObject("account_id", Integer.class);
        AccountReference account = accountId == null ? null
                : new AccountReference(accountId, rs.getString("account_number"), rs.getString("account_name"));
        return new ConceptResponse(
                rs.getInt("id"),
                ChargeType.valueOf(rs.getString("charge_type")),
                rs.getString("code"),
                name,
                fullName(name, group, category),
                rs.getBoolean("is_default"),
                rs.getBoolean("is_active"),
                group,
                category,
                account,
                rs.getBigDecimal("amount"),
                null);
    };

    private final JdbcTemplate jdbc;

    public BillableConceptQueryRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Activos e inactivos: los activos primero y, después, por nombre.
     *
     * @param type              {@code null}: todos los tipos
     * @param disciplineId      {@code null}: sin filtrar; con una, solo los conceptos de sus grupos
     * @param disciplineGroupId {@code null}: sin filtrar; con uno, solo los conceptos de ese grupo
     */
    public List<ConceptResponse> find(ChargeType type, Integer disciplineId, Integer disciplineGroupId,
                                      LocalDate today) {
        StringBuilder sql = new StringBuilder(SELECT);
        List<Object> params = new ArrayList<>();
        params.add(Date.valueOf(today));
        if (type != null) {
            sql.append(" AND bc.charge_type = ?::charge_type");
            params.add(type.name());
        }
        if (disciplineId != null) {
            sql.append(" AND g.discipline_id = ?");
            params.add(disciplineId);
        }
        if (disciplineGroupId != null) {
            sql.append(" AND bc.discipline_group_id = ?");
            params.add(disciplineGroupId);
        }
        sql.append(" ORDER BY bc.is_active DESC, lower(bc.name), bc.id");
        return jdbc.query(sql.toString(), CONCEPT, params.toArray());
    }

    public Optional<ConceptResponse> findById(Integer id, LocalDate today) {
        return jdbc.query(SELECT + " AND bc.id = ?", CONCEPT, Date.valueOf(today), id).stream().findFirst();
    }

    Optional<ConceptPriceController.Concept> findPriceConcept(int id, LocalDate today) {
        return jdbc.query(SELECT + " AND bc.id = ?", (rs, row) -> {
            ConceptResponse concept = CONCEPT.mapRow(rs, row);
            return new ConceptPriceController.Concept(concept.id(), concept.fullName(), concept.isActive(),
                    concept.isDefault() && concept.group() != null ? rs.getBigDecimal("suggested_fee_amount") : null);
        }, Date.valueOf(today), id).stream().findFirst();
    }

    /**
     * La tarifa de un socio sin tarifa fija: la del grupo para su categoría o, si
     * no hay, el concepto por defecto del grupo. Vacío si el grupo no tiene ninguna.
     */
    public Optional<ConceptResponse> findApplicable(Integer groupId, Integer categoryId, LocalDate today) {
        return jdbc.query(SELECT + """
                 AND bc.charge_type = 'ACTIVITY' AND bc.is_active AND bc.discipline_group_id = ?
                 AND (bc.member_category_id = ? OR bc.is_default)
                ORDER BY bc.is_default LIMIT 1
                """, CONCEPT, Date.valueOf(today), groupId, categoryId).stream().findFirst();
    }

    /** La cuota societaria de la categoría: su concepto por defecto. Vacío si no tiene uno activo. */
    public Optional<ConceptResponse> findMembership(Integer categoryId, LocalDate today) {
        return jdbc.query(SELECT + """
                 AND bc.charge_type = 'MEMBERSHIP' AND bc.is_active AND bc.is_default AND bc.member_category_id = ?
                """, CONCEPT, Date.valueOf(today), categoryId).stream().findFirst();
    }

    /** «Vóley · Sub-14 — Matrícula», «Cadete — Seguro» o, en un esporádico, su nombre. */
    public static String fullName(String name, GroupReference group, CategoryReference category) {
        String owner;
        if (group != null) {
            owner = group.discipline().name() + " · " + group.name();
        } else if (category != null) {
            owner = category.name();
        } else {
            return name;
        }
        return name == null ? owner : owner + " — " + name;
    }
}
