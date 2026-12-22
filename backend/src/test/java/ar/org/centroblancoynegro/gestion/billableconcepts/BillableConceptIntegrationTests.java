package ar.org.centroblancoynegro.gestion.billableconcepts;

import ar.org.centroblancoynegro.gestion.config.ClockConfig;
import jakarta.persistence.EntityManager;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * US-79: catálogo de conceptos. Corre contra la base de tests; cada test se
 * deshace al terminar. El reloj queda fijo a las 22:00 del club del 24/09/2026,
 * cuando en UTC ya es el día siguiente.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class BillableConceptIntegrationTests {

    private static final String PASSWORD = "Prueba2026";
    private static final String URL = "/api/billable-concepts";

    @TestConfiguration
    static class FixedClock {
        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(Instant.parse("2026-09-25T01:00:00Z"), ClockConfig.CLUB_ZONE);
        }
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    EntityManager entityManager;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    ObjectMapper json;

    private MockHttpSession session;
    private int ownAccountId;
    private int groupAccountId;
    private int categoryAccountId;
    private int disciplineId;
    private int groupId;
    private int categoryId;
    private int groupGeneralId;
    private int categoryGeneralId;

    @BeforeEach
    void setUp() throws Exception {
        session = login("STAFF");
        ownAccountId = insertAccount("9.7.1", "INCOME", true, true);
        groupAccountId = insertAccount("9.7.2", "INCOME", true, true);
        categoryAccountId = insertAccount("9.7.3", "INCOME", true, true);
        disciplineId = insertDiscipline("Zq Vóley");
        groupId = insertGroup(disciplineId, "Sub-14", groupAccountId);
        categoryId = insertCategory("Zq Cadete", categoryAccountId);
        groupGeneralId = insertConcept("ACTIVITY", null, groupId, null, true, true);
        categoryGeneralId = insertConcept("MEMBERSHIP", null, null, categoryId, true, true);
    }

    // ---- Alta ------------------------------------------------------------

    @Test
    void create_other_isActiveAndWithoutGroupOrCategory() throws Exception {
        ResultActions response = create(other("  Alquiler de cancha ", " ZQ-01 ", ownAccountId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.chargeType").value("OTHER"))
                .andExpect(jsonPath("$.code").value("ZQ-01"))
                .andExpect(jsonPath("$.name").value("Alquiler de cancha"))
                .andExpect(jsonPath("$.fullName").value("Alquiler de cancha"))
                .andExpect(jsonPath("$.isDefault").value(false))
                .andExpect(jsonPath("$.isActive").value(true))
                .andExpect(jsonPath("$.group").value(nullValue()))
                .andExpect(jsonPath("$.category").value(nullValue()))
                .andExpect(jsonPath("$.account.id").value(ownAccountId))
                .andExpect(jsonPath("$.account.numberCode").value("9.7.1"))
                .andExpect(jsonPath("$.account.name").value("Cuenta 9.7.1"))
                .andExpect(jsonPath("$.currentPrice").value(nullValue()));
        response.andExpect(header().string("Location", URL + "/" + idOf(response)));
    }

    @Test
    void create_otherWithoutAccount_isAccepted() throws Exception {
        create(other("Carnet", "ZQ-02", null))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.account").value(nullValue()));
    }

    @Test
    void create_forAGroup_isActiveAndNotDefault() throws Exception {
        create(activity("Matrícula", groupId, null))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.chargeType").value("ACTIVITY"))
                .andExpect(jsonPath("$.code").value(nullValue()))
                .andExpect(jsonPath("$.name").value("Matrícula"))
                .andExpect(jsonPath("$.fullName").value("Zq Vóley · Sub-14 — Matrícula"))
                .andExpect(jsonPath("$.isDefault").value(false))
                .andExpect(jsonPath("$.isActive").value(true))
                .andExpect(jsonPath("$.group.id").value(groupId))
                .andExpect(jsonPath("$.group.name").value("Sub-14"))
                .andExpect(jsonPath("$.group.discipline.id").value(disciplineId))
                .andExpect(jsonPath("$.group.discipline.name").value("Zq Vóley"))
                .andExpect(jsonPath("$.category").value(nullValue()))
                .andExpect(jsonPath("$.account.id").value(groupAccountId));
    }

    @Test
    void create_forAGroupAndCategory_isTheRateOfThatCategory_withTheAccountOfTheGroup() throws Exception {
        create(activity("Cadetes", groupId, categoryId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fullName").value("Zq Vóley · Sub-14 — Cadetes"))
                .andExpect(jsonPath("$.category.id").value(categoryId))
                .andExpect(jsonPath("$.category.name").value("Zq Cadete"))
                .andExpect(jsonPath("$.account.id").value(groupAccountId));
    }

    @Test
    void create_forACategory_isActiveAndNotDefault() throws Exception {
        create(membership("Seguro", categoryId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.chargeType").value("MEMBERSHIP"))
                .andExpect(jsonPath("$.fullName").value("Zq Cadete — Seguro"))
                .andExpect(jsonPath("$.isDefault").value(false))
                .andExpect(jsonPath("$.isActive").value(true))
                .andExpect(jsonPath("$.group").value(nullValue()))
                .andExpect(jsonPath("$.category.id").value(categoryId))
                .andExpect(jsonPath("$.account.id").value(categoryAccountId));
    }

    @Test
    void create_withMissingData_isRejected() throws Exception {
        expectInvalid(create(body(null, "Algo", "ZQ-03", null, null, null)), "chargeType");
        expectInvalid(create(other(" ", null, null)), "name", "code");
        expectInvalid(create(activity("  ", groupId, null)), "name");
        expectInvalid(create(activity("Matrícula", null, null)), "disciplineGroupId");
        expectInvalid(create(membership(null, null)), "name", "memberCategoryId");
    }

    @Test
    void create_withDataOfAnotherType_isRejected() throws Exception {
        expectInvalid(create(body("OTHER", "Algo", "ZQ-03", null, groupId, categoryId)),
                "disciplineGroupId", "memberCategoryId");
        expectInvalid(create(body("ACTIVITY", "Algo", "ZQ-03", ownAccountId, groupId, null)),
                "code", "incomeAccountId");
        expectInvalid(create(body("MEMBERSHIP", "Algo", "ZQ-03", ownAccountId, groupId, categoryId)),
                "code", "incomeAccountId", "disciplineGroupId");
    }

    @Test
    void create_withValuesThatDoNotFitOrDoNotExist_isRejected() throws Exception {
        expectInvalid(create(other("x".repeat(81), "y".repeat(31), -1)), "name", "code", "incomeAccountId");
        expectInvalid(create(activity("x".repeat(81), -1, -1)), "name", "disciplineGroupId", "memberCategoryId");
        expectInvalid(create(body("CUOTA", "Algo", null, null, null, null)), "chargeType");
    }

    @Test
    void create_withACodeInUse_tellsWhichConceptHasIt_evenIfInactive() throws Exception {
        int owner = insertOther("Alquiler viejo", "ZQ-04", null, false);
        create(other("Alquiler", "zq-04", null))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("DUPLICATE_VALUE"))
                .andExpect(jsonPath("$.details.fields", contains("code")))
                .andExpect(jsonPath("$.details.concept.id").value(owner))
                .andExpect(jsonPath("$.details.concept.fullName").value("Alquiler viejo"));
    }

    @Test
    void create_withARepeatedSuffix_isRejectedOnlyAmongTheActiveOnesOfTheSameOwner() throws Exception {
        insertConcept("ACTIVITY", "Matrícula", groupId, null, false, true);
        insertConcept("ACTIVITY", "Uniforme", groupId, null, false, false);
        insertConcept("MEMBERSHIP", "Seguro", null, categoryId, false, true);

        expectRepeatedSuffix(create(activity("MATRÍCULA", groupId, null)));
        expectRepeatedSuffix(create(membership("Seguro", categoryId)));

        create(activity("Uniforme", groupId, null)).andExpect(status().isCreated());
        create(activity("Matrícula", insertGroup(disciplineId, "Sub-16", null), null))
                .andExpect(status().isCreated());
        // La tarifa de un grupo para la categoría no ocupa los agregados de la categoría.
        create(activity("Beca", groupId, categoryId)).andExpect(status().isCreated());
        create(membership("Beca", categoryId)).andExpect(status().isCreated());
    }

    @Test
    void create_withARepeatedCategoryRate_isRejected() throws Exception {
        int rate = insertConcept("ACTIVITY", "Cadetes", groupId, categoryId, false, true);
        expectCode(create(activity("Otra tarifa", groupId, categoryId)), 409, "DUPLICATE_CATEGORY_RATE")
                .andExpect(jsonPath("$.details").doesNotExist());

        jdbc.update("UPDATE billable_concepts SET is_active = false WHERE id = ?", rate);
        create(activity("Otra tarifa", groupId, categoryId)).andExpect(status().isCreated());
    }

    @ParameterizedTest
    @CsvSource({"INCOME,true,false,INACTIVE", "INCOME,false,true,NOT_POSTABLE", "EXPENSE,true,true,NOT_INCOME"})
    void createOrUpdate_withAnAccountThatCannotBeUsed_isRejected(String type, boolean postable, boolean active,
                                                                String reason) throws Exception {
        int account = insertAccount("9.7.9", type, postable, active);
        int existing = insertOther("Carnet", "ZQ-05", null, true);

        expectReason(create(other("Algo", "ZQ-06", account)), "INVALID_ACCOUNT", reason);
        expectReason(update(existing, "Carnet", "ZQ-05", account), "INVALID_ACCOUNT", reason);
    }

    @Test
    void create_withAnInactiveGroupDisciplineOrCategory_isRejected() throws Exception {
        jdbc.update("UPDATE member_categories SET is_active = false WHERE id = ?", categoryId);
        expectCode(create(membership("Seguro", categoryId)), 409, "CATEGORY_INACTIVE");
        expectCode(create(activity("Cadetes", groupId, categoryId)), 409, "CATEGORY_INACTIVE");

        jdbc.update("UPDATE disciplines SET is_active = false WHERE id = ?", disciplineId);
        expectReason(create(activity("Matrícula", groupId, null)), "GROUP_INACTIVE", "DISCIPLINE");

        jdbc.update("UPDATE discipline_groups SET is_active = false WHERE id = ?", groupId);
        expectReason(create(activity("Matrícula", groupId, null)), "GROUP_INACTIVE", "GROUP");
    }

    // ---- Por defecto -----------------------------------------------------

    @Test
    void makeDefault_unmarksThePreviousOne_whichTakesItsOwnSuffix() throws Exception {
        int groupOther = insertConcept("ACTIVITY", "Medio mes", groupId, null, false, true);
        int categoryOther = insertConcept("MEMBERSHIP", "Seguro", null, categoryId, false, true);

        act(groupOther, "make-default").andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(groupOther))
                .andExpect(jsonPath("$.isDefault").value(true))
                .andExpect(jsonPath("$.name").value("Medio mes"));
        act(categoryOther, "make-default").andExpect(status().isOk())
                .andExpect(jsonPath("$.isDefault").value(true));

        for (int previous : new int[]{groupGeneralId, categoryGeneralId}) {
            assertThat(row(previous)).containsEntry("is_default", false).containsEntry("is_active", true)
                    .containsEntry("name", "General");
        }
    }

    @Test
    void makeDefault_canGoBackToThePreviousOne() throws Exception {
        int other = insertConcept("ACTIVITY", "Medio mes", groupId, null, false, true);
        act(other, "make-default").andExpect(status().isOk());
        act(groupGeneralId, "make-default").andExpect(status().isOk()).andExpect(jsonPath("$.isDefault").value(true));
        assertThat(row(other)).containsEntry("is_default", false).containsEntry("name", "Medio mes");
    }

    @Test
    void makeDefault_whenAnotherConceptIsAlreadyCalledGeneral_doesNotRepeatTheSuffix() throws Exception {
        int other = insertConcept("ACTIVITY", "general", groupId, null, false, true);
        act(other, "make-default").andExpect(status().isOk());
        assertThat(row(groupGeneralId)).containsEntry("is_default", false).containsEntry("name", "General 2");
    }

    @Test
    void makeDefault_ofTheDefault_changesNothing() throws Exception {
        act(groupGeneralId, "make-default").andExpect(status().isOk())
                .andExpect(jsonPath("$.isDefault").value(true))
                .andExpect(jsonPath("$.name").value(nullValue()));
    }

    @Test
    void makeDefault_ofARateAnInactiveOrAnOther_isRejected() throws Exception {
        int rate = insertConcept("ACTIVITY", "Cadetes", groupId, categoryId, false, true);
        int inactive = insertConcept("ACTIVITY", "Matrícula", groupId, null, false, false);
        int other = insertOther("Carnet", "ZQ-07", null, true);

        expectReason(act(rate, "make-default"), "CANNOT_MAKE_DEFAULT", "CATEGORY_RATE");
        expectReason(act(inactive, "make-default"), "CANNOT_MAKE_DEFAULT", "INACTIVE");
        expectReason(act(other, "make-default"), "CANNOT_MAKE_DEFAULT", "OTHER");
        assertThat(row(groupGeneralId)).containsEntry("is_default", true);
    }

    // ---- Edición ---------------------------------------------------------

    @Test
    void update_other_savesNameCodeAndAccount_withoutChangingIssuedCharges() throws Exception {
        int id = insertOther("Carnet", "ZQ-08", ownAccountId, true);
        long charge = insertCharge(id, "Carnet - Septiembre 2026", ownAccountId);

        update(id, "Reposición de carnet", "ZQ-09", groupAccountId).andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Reposición de carnet"))
                .andExpect(jsonPath("$.fullName").value("Reposición de carnet"))
                .andExpect(jsonPath("$.code").value("ZQ-09"))
                .andExpect(jsonPath("$.account.id").value(groupAccountId));
        update(id, "Reposición de carnet", "ZQ-09", null).andExpect(status().isOk())
                .andExpect(jsonPath("$.account").value(nullValue()));

        expectUnchangedCharge(charge, "Carnet - Septiembre 2026");
    }

    @Test
    void update_other_canKeepItsCode_butNotTakeAnother() throws Exception {
        int id = insertOther("Carnet", "ZQ-08", null, true);
        insertOther("Alquiler", "ZQ-10", null, false);

        update(id, "Carnet nuevo", "ZQ-08", null).andExpect(status().isOk());
        expectCode(update(id, "Carnet", "ZQ-10", null), 409, "DUPLICATE_VALUE")
                .andExpect(jsonPath("$.details.fields", contains("code")))
                .andExpect(jsonPath("$.details.concept.fullName").value("Alquiler"));
        expectInvalid(update(id, null, "", null), "name", "code");
    }

    @Test
    void update_ofAGroupOrCategory_changesOnlyTheSuffix() throws Exception {
        int ofGroup = insertConcept("ACTIVITY", "Matrícula", groupId, null, false, true);
        int ofCategory = insertConcept("MEMBERSHIP", "Seguro", null, categoryId, false, true);

        update(ofGroup, "Inscripción", null, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Zq Vóley · Sub-14 — Inscripción"));
        update(ofCategory, "Seguro anual", null, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Zq Cadete — Seguro anual"));

        expectInvalid(update(ofGroup, "Inscripción", "ZQ-11", ownAccountId), "code", "incomeAccountId");
    }

    @Test
    void update_ignoresTypeGroupAndCategory() throws Exception {
        int id = insertConcept("ACTIVITY", "Matrícula", groupId, null, false, true);
        Map<String, Object> body = body("OTHER", "Matrícula 2", null, null, null, categoryId);
        send(put(URL + "/" + id), body).andExpect(status().isOk())
                .andExpect(jsonPath("$.chargeType").value("ACTIVITY"))
                .andExpect(jsonPath("$.group.id").value(groupId))
                .andExpect(jsonPath("$.category").value(nullValue()));
    }

    @Test
    void update_theSuffixIsRequiredExceptInTheDefault() throws Exception {
        int id = insertConcept("ACTIVITY", "Matrícula", groupId, null, false, true);
        expectInvalid(update(id, " ", null, null), "name");

        update(groupGeneralId, "Cuota", null, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Zq Vóley · Sub-14 — Cuota"));
        update(groupGeneralId, null, null, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Zq Vóley · Sub-14"));
    }

    @Test
    void update_withARepeatedSuffix_isRejectedWhileItIsActive() throws Exception {
        int active = insertConcept("ACTIVITY", "Matrícula", groupId, null, false, true);
        int inactive = insertConcept("ACTIVITY", "Uniforme", groupId, null, false, false);
        insertConcept("ACTIVITY", "Medio mes", groupId, null, false, true);

        expectRepeatedSuffix(update(active, "medio mes", null, null));
        update(active, "MATRÍCULA", null, null).andExpect(status().isOk());
        update(inactive, "Medio mes", null, null).andExpect(status().isOk());
        expectRepeatedSuffix(act(inactive, "reactivate"));
    }

    // ---- Desactivar y reactivar ------------------------------------------

    @Test
    void deactivate_andReactivate_doNotChangeIssuedCharges() throws Exception {
        int id = insertOther("Carnet", "ZQ-12", ownAccountId, true);
        long charge = insertCharge(id, "Carnet - Septiembre 2026", ownAccountId);

        act(id, "deactivate").andExpect(status().isOk()).andExpect(jsonPath("$.isActive").value(false));
        expectUnchangedCharge(charge, "Carnet - Septiembre 2026");
        act(id, "deactivate").andExpect(status().isOk()).andExpect(jsonPath("$.isActive").value(false));

        act(id, "reactivate").andExpect(status().isOk()).andExpect(jsonPath("$.isActive").value(true))
                .andExpect(jsonPath("$.isDefault").value(false));
        act(id, "reactivate").andExpect(status().isOk()).andExpect(jsonPath("$.isActive").value(true));
    }

    @Test
    void deactivate_theDefaultOrTheEnrollmentConcept_isRejected() throws Exception {
        int enrollment = insertOther("Inscripción", "ZQ-13", null, true);
        jdbc.update("UPDATE club_settings SET enrollment_concept_id = ?", enrollment);

        expectReason(act(groupGeneralId, "deactivate"), "CANNOT_DEACTIVATE", "DEFAULT");
        expectReason(act(categoryGeneralId, "deactivate"), "CANNOT_DEACTIVATE", "DEFAULT");
        expectReason(act(enrollment, "deactivate"), "CANNOT_DEACTIVATE", "ENROLLMENT_CONCEPT");
        assertThat(row(enrollment)).containsEntry("is_active", true);
    }

    @Test
    void reactivate_neverComesBackAsTheDefault() throws Exception {
        jdbc.update("UPDATE billable_concepts SET is_active = false WHERE id = ?", groupGeneralId);
        insertConcept("ACTIVITY", "Medio mes", groupId, null, true, true);

        act(groupGeneralId, "reactivate").andExpect(status().isOk())
                .andExpect(jsonPath("$.isActive").value(true))
                .andExpect(jsonPath("$.isDefault").value(false))
                .andExpect(jsonPath("$.name").value("General"));
    }

    @Test
    void reactivate_withTheRateTaken_isRejected() throws Exception {
        int old = insertConcept("ACTIVITY", "Cadetes 2025", groupId, categoryId, false, false);
        insertConcept("ACTIVITY", "Cadetes", groupId, categoryId, false, true);
        expectCode(act(old, "reactivate"), 409, "DUPLICATE_CATEGORY_RATE");
        assertThat(row(old)).containsEntry("is_active", false);
    }

    @Test
    void reactivate_withTheGroupDisciplineOrCategoryInactive_isRejected() throws Exception {
        int ofGroup = insertConcept("ACTIVITY", "Matrícula", groupId, null, false, false);
        int rate = insertConcept("ACTIVITY", "Cadetes", groupId, categoryId, false, false);
        int ofCategory = insertConcept("MEMBERSHIP", "Seguro", null, categoryId, false, false);

        jdbc.update("UPDATE member_categories SET is_active = false WHERE id = ?", categoryId);
        expectCode(act(ofCategory, "reactivate"), 409, "CATEGORY_INACTIVE");
        expectCode(act(rate, "reactivate"), 409, "CATEGORY_INACTIVE");
        jdbc.update("UPDATE disciplines SET is_active = false WHERE id = ?", disciplineId);
        expectReason(act(ofGroup, "reactivate"), "GROUP_INACTIVE", "DISCIPLINE");
        jdbc.update("UPDATE discipline_groups SET is_active = false WHERE id = ?", groupId);
        expectReason(act(ofGroup, "reactivate"), "GROUP_INACTIVE", "GROUP");
    }

    @Test
    void anUnknownConcept_isNotFound() throws Exception {
        expectCode(update(-1, "Algo", null, null), 404, "CONCEPT_NOT_FOUND");
        for (String action : List.of("make-default", "deactivate", "reactivate")) {
            expectCode(act(-1, action), 404, "CONCEPT_NOT_FOUND");
        }
    }

    // ---- Listado ---------------------------------------------------------

    @Test
    void find_returnsActiveAndInactive_withTheCurrentPrice() throws Exception {
        int inactive = insertConcept("ACTIVITY", "Matrícula", groupId, null, false, false);
        insertPrice(groupGeneralId, "9000", "2026-03-01");
        insertPrice(groupGeneralId, "13000.50", "2026-09-24");
        insertPrice(groupGeneralId, "15000", "2026-09-25");

        String general = "$[?(@.id == " + groupGeneralId + ")]";
        send(get(URL), null).andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", hasItems(groupGeneralId, categoryGeneralId, inactive)))
                .andExpect(jsonPath(general + ".fullName", contains("Zq Vóley · Sub-14")))
                .andExpect(jsonPath(general + ".isDefault", contains(true)))
                .andExpect(jsonPath(general + ".currentPrice", contains(13000.50)))
                .andExpect(jsonPath("$[?(@.id == " + inactive + ")].isActive", contains(false)));
    }

    @Test
    void find_filtersByTypeAndDiscipline_withTheDefaultFirst() throws Exception {
        int otherDiscipline = insertDiscipline("Zq Ajedrez");
        int otherGroup = insertGroup(otherDiscipline, "Inicial", null);
        int otherGeneral = insertConcept("ACTIVITY", null, otherGroup, null, true, true);
        int suffix = insertConcept("ACTIVITY", "Abono", groupId, null, false, true);
        int sporadic = insertOther("Carnet", "ZQ-14", null, true);

        send(get(URL).param("disciplineId", "" + disciplineId), null)
                .andExpect(jsonPath("$[*].id", contains(groupGeneralId, suffix)));
        send(get(URL).param("type", "ACTIVITY"), null)
                .andExpect(jsonPath("$[*].id", hasItems(otherGeneral, groupGeneralId, suffix)))
                .andExpect(jsonPath("$[*].id", not(hasItem(sporadic))))
                .andExpect(jsonPath("$[*].id", not(hasItem(categoryGeneralId))));
        send(get(URL).param("type", "MEMBERSHIP"), null)
                .andExpect(jsonPath("$[*].id", hasItem(categoryGeneralId)))
                .andExpect(jsonPath("$[*].id", not(hasItem(groupGeneralId))));
        send(get(URL).param("type", "OTHER"), null)
                .andExpect(jsonPath("$[*].id", hasItem(sporadic)))
                .andExpect(jsonPath("$[*].id", not(hasItem(groupGeneralId))));
        send(get(URL).param("type", "OTHER").param("disciplineId", "" + disciplineId), null)
                .andExpect(jsonPath("$.length()").value(0));
        expectInvalid(send(get(URL).param("disciplineId", "abc"), null), "disciplineId");
    }

    @Test
    void find_byGroup_returnsOnlyItsConcepts_theDefaultFirst() throws Exception {
        int sibling = insertGroup(disciplineId, "Sub-16", null);
        int siblingGeneral = insertConcept("ACTIVITY", null, sibling, null, true, true);
        int rate = insertConcept("ACTIVITY", "Cadetes", groupId, categoryId, false, true);
        int inactive = insertConcept("ACTIVITY", "Abono", groupId, null, false, false);

        send(get(URL).param("type", "ACTIVITY").param("disciplineGroupId", "" + groupId), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", contains(groupGeneralId, rate, inactive)));
        send(get(URL).param("disciplineId", "" + disciplineId).param("disciplineGroupId", "" + sibling), null)
                .andExpect(jsonPath("$[*].id", contains(siblingGeneral)));
        send(get(URL).param("type", "OTHER").param("disciplineGroupId", "" + groupId), null)
                .andExpect(jsonPath("$.length()").value(0));
        expectInvalid(send(get(URL).param("disciplineGroupId", "abc"), null), "disciplineGroupId");
    }

    // ---- Permisos --------------------------------------------------------

    @ParameterizedTest
    @ValueSource(strings = {"ACCOUNTANT", "GATEKEEPER", "TEACHER", "MEMBER", "COLLECTOR"})
    void withoutTheRole_onlyTheListIsAllowed(String role) throws Exception {
        session = login(role);
        send(get(URL), null).andExpect(status().isOk());

        expectCode(create(other("Carnet", "ZQ-15", null)), 403, "FORBIDDEN");
        expectCode(update(groupGeneralId, "Algo", null, null), 403, "FORBIDDEN");
        for (String action : List.of("make-default", "deactivate", "reactivate")) {
            expectCode(act(groupGeneralId, action), 403, "FORBIDDEN");
        }
    }

    @Test
    void theAdministrator_canManage() throws Exception {
        session = login("ADMIN");
        create(other("Carnet", "ZQ-16", null)).andExpect(status().isCreated());
    }

    @Test
    void withoutSession_everyEndpointAnswersUnauthenticated() throws Exception {
        session = new MockHttpSession();
        expectCode(send(get(URL), null), 401, "UNAUTHENTICATED");
        expectCode(create(other("Carnet", "ZQ-17", null)), 401, "UNAUTHENTICATED");
        expectCode(update(groupGeneralId, "Algo", null, null), 401, "UNAUTHENTICATED");
        for (String action : List.of("make-default", "deactivate", "reactivate")) {
            expectCode(act(groupGeneralId, action), 401, "UNAUTHENTICATED");
        }
    }

    // ---- Precios (US-36) -------------------------------------------------

    @Test
    void prices_keepHistoryAndRestoreThePreviousPriceOnDeletion() throws Exception {
        String url = URL + "/" + groupGeneralId + "/prices";
        jdbc.update("UPDATE disciplines SET suggested_fee_amount = 8500 WHERE id = ?", disciplineId);
        send(get(url), null)
                .andExpect(jsonPath("$.concept.name").value("Zq Vóley · Sub-14"))
                .andExpect(jsonPath("$.concept.suggestedPrice").value(8500))
                .andExpect(jsonPath("$.items").isEmpty());
        send(post(url), price(7500, "2026-09-21"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.isCurrent").value(true))
                .andExpect(jsonPath("$.editable").value(true));
        int id = idOf(send(post(url), price(0, "2026-09-24")).andExpect(status().isCreated()));
        send(get(url), null)
                .andExpect(jsonPath("$.items[*].validFrom", contains("2026-09-24", "2026-09-21")))
                .andExpect(jsonPath("$.items[*].isCurrent", contains(true, false)))
                .andExpect(jsonPath("$.items[0].amount").value(0));
        send(put(url + "/" + id), price(8000, "2026-09-24")).andExpect(status().isOk());
        send(put(url + "/" + id), price(8000, "2026-09-20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isCurrent").value(false))
                .andExpect(jsonPath("$.editable").value(true));
        send(put(url + "/" + id), price(8000, "2026-09-23")).andExpect(status().isOk());
        send(delete(url + "/" + id), null).andExpect(status().isNoContent());
        send(get(url), null)
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].isCurrent").value(true))
                .andExpect(jsonPath("$.items[0].amount").value(7500));
    }

    @Test
    void prices_validateDatesAndAmountsPerConcept() throws Exception {
        String url = URL + "/" + groupGeneralId + "/prices";
        expectInvalid(send(post(url), null), "amount", "validFrom");
        expectInvalid(send(post(url), price(-1, "2026-09-25")), "amount", "validFrom");
        int id = idOf(send(post(url), price(150, "2026-09-24")).andExpect(status().isCreated()));
        expectInvalid(send(put(url + "/" + id), price(-1, "2026-09-25")), "amount", "validFrom");
        expectCode(send(post(url), price(200, "2026-09-24")), 409, "DUPLICATE_PRICE_DATE")
                .andExpect(jsonPath("$.details.amount").value(150));
        send(post(url), price(250, "2026-09-23")).andExpect(status().isCreated());
        expectCode(send(put(url + "/" + id), price(200, "2026-09-23")), 409, "DUPLICATE_PRICE_DATE")
                .andExpect(jsonPath("$.details.amount").value(250));
        String categoryUrl = URL + "/" + categoryGeneralId + "/prices";
        send(post(categoryUrl), price(200, "2026-09-24")).andExpect(status().isCreated());
        send(get(categoryUrl), null).andExpect(jsonPath("$.concept.suggestedPrice").value(nullValue()));
        expectCode(send(delete(categoryUrl + "/" + id), null), 404, "PRICE_NOT_FOUND");
    }

    @Test
    void prices_checkCreationDayInBuenosAiresAndRecheckConceptActivity() throws Exception {
        int concept = insertOther("Alquiler", "ZQ-US36", ownAccountId, true);
        String url = URL + "/" + concept + "/prices";
        int id = jdbc.queryForObject("""
                INSERT INTO concept_prices (concept_id, amount, valid_from, created_at)
                VALUES (?, 150, DATE '2026-09-24', TIMESTAMPTZ '2026-09-24 02:59:00+00') RETURNING id
                """, Integer.class, concept);
        send(get(url), null).andExpect(jsonPath("$.items[0].editable").value(false));
        expectCode(send(put(url + "/" + id), price(200, "2026-09-24")), 409, "PRICE_NOT_EDITABLE");
        expectCode(send(delete(url + "/" + id), null), 409, "PRICE_NOT_EDITABLE");
        int editable = idOf(send(post(url), price(200, "2026-09-23")).andExpect(status().isCreated()));
        act(concept, "deactivate").andExpect(status().isOk());
        expectCode(send(post(url), price(250, "2026-09-22")), 409, "CONCEPT_INACTIVE");
        expectCode(send(put(url + "/" + editable), price(250, "2026-09-23")), 409, "CONCEPT_INACTIVE");
        expectCode(send(delete(url + "/" + editable), null), 409, "CONCEPT_INACTIVE");
        send(get(url), null).andExpect(jsonPath("$.concept.isActive").value(false));
        expectCode(send(get(URL + "/-1/prices"), null), 404, "CONCEPT_NOT_FOUND");
    }

    @Test
    void prices_requireSessionAndOnlyStaffOrAdminCanWrite() throws Exception {
        String url = URL + "/" + groupGeneralId + "/prices";
        for (MockHttpServletRequestBuilder request :
                List.of(get(url), post(url), put(url + "/1"), delete(url + "/1"))) {
            expectCode(mvc.perform(request), 401, "UNAUTHENTICATED");
        }
        session = login("COLLECTOR");
        send(get(url), null).andExpect(status().isOk());
        expectCode(send(post(url), price(100, "2026-09-24")), 403, "FORBIDDEN");
        expectCode(send(put(url + "/1"), price(100, "2026-09-24")), 403, "FORBIDDEN");
        expectCode(send(delete(url + "/1"), null), 403, "FORBIDDEN");
        session = login("ADMIN");
        int id = idOf(send(post(url), price(100, "2026-09-24")).andExpect(status().isCreated()));
        send(delete(url + "/" + id), null).andExpect(status().isNoContent());
        send(get(url), null).andExpect(jsonPath("$.items").isEmpty());
    }

    // ---- Ayudas: pedidos -------------------------------------------------

    private static Map<String, Object> price(int amount, String date) {
        return Map.of("amount", amount, "validFrom", date);
    }

    private static Map<String, Object> body(String type, String name, String code, Integer accountId,
                                            Integer groupId, Integer categoryId) {
        Map<String, Object> body = new HashMap<>();
        body.put("chargeType", type);
        body.put("name", name);
        body.put("code", code);
        body.put("incomeAccountId", accountId);
        body.put("disciplineGroupId", groupId);
        body.put("memberCategoryId", categoryId);
        return body;
    }

    private static Map<String, Object> other(String name, String code, Integer accountId) {
        return body("OTHER", name, code, accountId, null, null);
    }

    private static Map<String, Object> activity(String name, Integer groupId, Integer categoryId) {
        return body("ACTIVITY", name, null, null, groupId, categoryId);
    }

    private static Map<String, Object> membership(String name, Integer categoryId) {
        return body("MEMBERSHIP", name, null, null, null, categoryId);
    }

    private ResultActions create(Map<String, Object> body) throws Exception {
        return send(post(URL), body);
    }

    private ResultActions update(int id, String name, String code, Integer accountId) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("name", name);
        body.put("code", code);
        body.put("incomeAccountId", accountId);
        return send(put(URL + "/" + id), body);
    }

    private ResultActions act(int id, String action) throws Exception {
        return send(post(URL + "/" + id + "/" + action), null);
    }

    /** Cada pedido lee de la base, como en la aplicación: la transacción del test comparte las entidades. */
    private ResultActions send(MockHttpServletRequestBuilder request, Map<String, Object> body) throws Exception {
        entityManager.flush();
        entityManager.clear();
        Cookie xsrf = xsrf();
        request.session(session).cookie(xsrf).header("X-XSRF-TOKEN", xsrf.getValue());
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        return mvc.perform(request);
    }

    private ResultActions expectCode(ResultActions response, int status, String code) throws Exception {
        return response.andExpect(status().is(status))
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.code").value(code));
    }

    private void expectReason(ResultActions response, String code, String reason) throws Exception {
        expectCode(response, 409, code).andExpect(jsonPath("$.details.reason").value(reason));
    }

    private void expectInvalid(ResultActions response, String... fields) throws Exception {
        expectCode(response, 400, "VALIDATION_ERROR").andExpect(jsonPath("$.details.fields", contains(fields)));
    }

    private void expectRepeatedSuffix(ResultActions response) throws Exception {
        expectCode(response, 409, "DUPLICATE_VALUE")
                .andExpect(jsonPath("$.details.fields", contains("name")))
                .andExpect(jsonPath("$.details.concept").doesNotExist());
    }

    private int idOf(ResultActions response) throws Exception {
        return json.readTree(response.andReturn().getResponse().getContentAsString()).get("id").asInt();
    }

    // ---- Ayudas: datos ---------------------------------------------------

    private Map<String, Object> row(int conceptId) {
        return jdbc.queryForMap("SELECT name, is_default, is_active FROM billable_concepts WHERE id = ?", conceptId);
    }

    private void expectUnchangedCharge(long chargeId, String description) {
        Map<String, Object> charge = jdbc.queryForMap("""
                SELECT description, amount, income_account_id, status::text AS status FROM charges WHERE id = ?
                """, chargeId);
        assertThat(charge).containsEntry("description", description)
                .containsEntry("amount", new BigDecimal("1500.00"))
                .containsEntry("income_account_id", ownAccountId)
                .containsEntry("status", "PENDING");
    }

    private int insertConcept(String type, String name, Integer groupId, Integer categoryId, boolean isDefault,
                              boolean active) {
        return jdbc.queryForObject("""
                INSERT INTO billable_concepts
                    (charge_type, name, discipline_group_id, member_category_id, is_default, is_active)
                VALUES (?::charge_type, ?, ?, ?, ?, ?) RETURNING id
                """, Integer.class, type, name, groupId, categoryId, isDefault, active);
    }

    private int insertOther(String name, String code, Integer accountId, boolean active) {
        return jdbc.queryForObject("""
                INSERT INTO billable_concepts (charge_type, name, code, income_account_id, is_active)
                VALUES ('OTHER', ?, ?, ?, ?) RETURNING id
                """, Integer.class, name, code, accountId, active);
    }

    private void insertPrice(int conceptId, String amount, String validFrom) {
        jdbc.update("INSERT INTO concept_prices (concept_id, amount, valid_from) VALUES (?, ?::numeric, ?::date)",
                conceptId, amount, validFrom);
    }

    private long insertCharge(int conceptId, String description, int accountId) {
        int personId = insertPerson("Socio", "US-79");
        Integer memberId = jdbc.queryForObject("""
                INSERT INTO members (person_id, member_number, member_category_id, status, joined_on)
                VALUES (?, 979001, ?, 'ACTIVE'::member_status, DATE '2026-01-10') RETURNING id
                """, Integer.class, personId, categoryId);
        Integer periodId = jdbc.queryForObject("""
                INSERT INTO billing_periods (year, month, due_date) VALUES (2099, 9, DATE '2099-09-10') RETURNING id
                """, Integer.class);
        return jdbc.queryForObject("""
                INSERT INTO charges (billing_period_id, member_id, billed_to_person_id, charge_type, concept_id,
                                     description, amount, income_account_id)
                VALUES (?, ?, ?, 'OTHER', ?, ?, 1500, ?) RETURNING id
                """, Long.class, periodId, memberId, personId, conceptId, description, accountId);
    }

    private int insertAccount(String numberCode, String type, boolean postable, boolean active) {
        return jdbc.queryForObject("""
                INSERT INTO accounts (number_code, name, account_type, is_postable, is_active)
                VALUES (?, ?, ?::account_type, ?, ?) RETURNING id
                """, Integer.class, numberCode, "Cuenta " + numberCode, type, postable, active);
    }

    private int insertDiscipline(String name) {
        return jdbc.queryForObject("INSERT INTO disciplines (name, icon) VALUES (?, 'lucide:trophy') RETURNING id",
                Integer.class, name);
    }

    private int insertGroup(int disciplineId, String name, Integer accountId) {
        return jdbc.queryForObject("""
                INSERT INTO discipline_groups (discipline_id, name, income_account_id) VALUES (?, ?, ?) RETURNING id
                """, Integer.class, disciplineId, name, accountId);
    }

    private int insertCategory(String name, Integer accountId) {
        return jdbc.queryForObject(
                "INSERT INTO member_categories (name, income_account_id) VALUES (?, ?) RETURNING id",
                Integer.class, name, accountId);
    }

    private int insertPerson(String firstName, String lastName) {
        return jdbc.queryForObject("INSERT INTO people (first_name, last_name) VALUES (?, ?) RETURNING id",
                Integer.class, firstName, lastName);
    }

    private Cookie xsrf() throws Exception {
        return mvc.perform(get("/api/auth/me")).andReturn().getResponse().getCookie("XSRF-TOKEN");
    }

    private MockHttpSession login(String role) throws Exception {
        String email = role.toLowerCase() + "@test.com";
        Integer userId = jdbc.queryForObject(
                "INSERT INTO users (person_id, email, password_hash) VALUES (?, ?, ?) RETURNING id",
                Integer.class, insertPerson("Usuario", role), email, passwordEncoder.encode(PASSWORD));
        jdbc.update("INSERT INTO user_roles (user_id, role) VALUES (?, ?::user_role)", userId, role);

        Cookie xsrf = xsrf();
        return (MockHttpSession) mvc.perform(post("/api/auth/login")
                        .cookie(xsrf)
                        .header("X-XSRF-TOKEN", xsrf.getValue())
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("email", email)
                        .param("password", PASSWORD))
                .andExpect(status().isNoContent())
                .andReturn().getRequest().getSession(false);
    }
}
