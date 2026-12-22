package ar.org.centroblancoynegro.gestion.charges;

import ar.org.centroblancoynegro.gestion.config.ClockConfig;
import jakarta.persistence.EntityManager;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * US-48: emitir manualmente cargos a un socio. Corre contra la base de tests con
 * el reloj fijo en el 09/10/2026 a las 23:30 de Argentina, cuando en UTC ya es
 * 10/10. Los períodos se crean en 2092 para no chocar con los que ya existan; que
 * estén vencidos o no depende solo de su fecha de vencimiento. Cada test se
 * deshace al terminar.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import(ChargeIssueIntegrationTests.FixedClock.class)
class ChargeIssueIntegrationTests {

    static final ZonedDateTime NOW = ZonedDateTime.of(2026, 10, 9, 23, 30, 0, 0, ClockConfig.CLUB_ZONE);
    static final LocalDate TODAY = NOW.toLocalDate();
    private static final LocalDate PAST = TODAY.minusDays(1);
    private static final int YEAR = 2092;

    @TestConfiguration
    static class FixedClock {
        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(NOW.toInstant(), ClockConfig.CLUB_ZONE);
        }
    }

    private static final String PASSWORD = "Prueba2026";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    EntityManager entityManager;

    private MockHttpSession staff;
    private int nextNumber = 994801;
    private int categoryAccount;
    private int groupAccount;
    private int otherAccount;
    private int categoryId;
    private int membershipId;
    private int disciplineId;
    private int groupId;
    private int generalId;
    private int rateId;
    private int halfId;
    private int insuranceId;
    private int personId;
    private int memberId;
    private long enrollmentId;
    private int march;
    private int april;

    @BeforeEach
    void setUp() throws Exception {
        categoryAccount = insertAccount("9.9.9.48.001");
        groupAccount = insertAccount("9.9.9.48.002");
        otherAccount = insertAccount("9.9.9.48.003");
        jdbc.update("UPDATE club_settings SET payment_due_day = 12 WHERE id = 1");

        categoryId = insertId("INSERT INTO member_categories (name, income_account_id) VALUES ('Cadete US-48', ?)",
                categoryAccount);
        membershipId = insertId("""
                INSERT INTO billable_concepts (charge_type, member_category_id, is_default)
                VALUES ('MEMBERSHIP', ?, true)""", categoryId);
        disciplineId = insertId("INSERT INTO disciplines (name, icon) VALUES ('Vóley US-48', 'tabler:swimming')");
        groupId = insertGroup("Sub-14", 3, 4, 5, 6);
        generalId = insertConcept(groupId, null, null);
        rateId = insertConcept(groupId, "Tarifa Cadete", categoryId);
        halfId = insertConcept(groupId, "Media cuota", null);
        insuranceId = insertOther("US48SEG", "Seguro deportivo US-48", otherAccount);
        price(membershipId, "8500.00", TODAY.minusDays(30));
        price(generalId, "12000.00", TODAY.minusDays(30));
        price(rateId, "9800.00", TODAY.minusDays(30));
        price(halfId, "4900.00", TODAY.minusDays(30));
        price(insuranceId, "3200.00", TODAY.minusDays(30));

        personId = insertPerson("Socio", LocalDate.of(1980, 5, 5));
        memberId = insertMember(personId);
        enrollmentId = enroll(memberId, groupId, null, LocalDate.of(2022, 3, 15), null);
        march = period(YEAR, 3, LocalDate.of(YEAR, 3, 10));
        april = period(YEAR, 4, LocalDate.of(YEAR, 4, 10));
        staff = login("STAFF");
    }

    // ---- Períodos ------------------------------------------------------------

    @Test
    void billingPeriods_bringsTheYear_inOrder() throws Exception {
        jdbc.update("""
                UPDATE billing_periods SET status = 'GENERATED', generated_at = ? WHERE id = ?
                """, NOW.toOffsetDateTime(), april);

        getAs(staff, "/api/billing-periods?year=" + YEAR)
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        [{"id": %d, "year": 2092, "month": 3, "dueDate": "2092-03-10", "status": "OPEN", "generatedAt": null},
                         {"id": %d, "year": 2092, "month": 4, "dueDate": "2092-04-10", "status": "GENERATED",
                          "generatedAt": "%s"}]
                        """.formatted(march, april, NOW.toInstant()), JsonCompareMode.STRICT));
        getAs(staff, "/api/billing-periods?year=2093").andExpect(jsonPath("$", empty()));
        problem(getAs(staff, "/api/billing-periods"), 400, "VALIDATION_ERROR")
                .andExpect(jsonPath("$.details.fields", contains("year")));
        problem(getAs(staff, "/api/billing-periods?year=abc"), 400, "VALIDATION_ERROR");
    }

    // ---- Previa --------------------------------------------------------------

    @Test
    void preview_bringsTheConceptsOfTheMember_andEachPeriod() throws Exception {
        jdbc.update("UPDATE billing_periods SET due_date = ? WHERE id = ?", Date.valueOf(PAST), march);

        preview("2092-04,2092-03")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.proposedDueDate").value("2026-11-12"))
                .andExpect(jsonPath("$.membership.concept.id").value(membershipId))
                .andExpect(jsonPath("$.membership.concept.currentPrice").value(8500.0))
                .andExpect(jsonPath("$.groups", hasSize(1)))
                .andExpect(jsonPath("$.groups[0].enrollmentId").value(enrollmentId))
                .andExpect(jsonPath("$.groups[0].group.id").value(groupId))
                .andExpect(jsonPath("$.groups[0].group.name").value("Sub-14"))
                .andExpect(jsonPath("$.groups[0].group.discipline.id").value(disciplineId))
                .andExpect(jsonPath("$.groups[0].group.discipline.name").value("Vóley US-48"))
                .andExpect(jsonPath("$.groups[0].proposedConceptId").value(rateId))
                .andExpect(jsonPath("$.groups[0].concepts[*].id", contains(rateId, halfId, generalId)))
                .andExpect(jsonPath("$.others[*].id", hasItem(insuranceId)))
                .andExpect(jsonPath("$.periods[*].month", contains(3, 4)))
                .andExpect(jsonPath("$.periods[*].isPastDue", contains(true, false)))
                .andExpect(jsonPath("$.periods[0].dueDate").value("2026-10-08"))
                .andExpect(jsonPath("$.periods[0].unavailable", empty()));
    }

    @Test
    void preview_withoutPeriods_bringsOnlyTheConcepts() throws Exception {
        getAs(staff, url() + "/preview")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.membership.concept.id").value(membershipId))
                .andExpect(jsonPath("$.periods", empty()));
    }

    /** La que vence hoy en Argentina no venció, aunque en UTC ya sea mañana. */
    @Test
    void preview_aPeriodThatIsDueToday_isNotPastDue() throws Exception {
        jdbc.update("UPDATE billing_periods SET due_date = ? WHERE id = ?", Date.valueOf(TODAY), march);
        preview("2092-03").andExpect(jsonPath("$.periods[0].isPastDue").value(false));
    }

    @Test
    void preview_proposesTheFixedRate_thenTheOneOfTheCategory_thenTheGeneral() throws Exception {
        jdbc.update("UPDATE enrollments SET concept_id = ? WHERE id = ?", halfId, enrollmentId);
        preview("2092-03").andExpect(jsonPath("$.groups[0].proposedConceptId").value(halfId));
        jdbc.update("UPDATE enrollments SET concept_id = NULL WHERE id = ?", enrollmentId);
        preview("2092-03").andExpect(jsonPath("$.groups[0].proposedConceptId").value(rateId));
        deactivate(rateId);
        preview("2092-03").andExpect(jsonPath("$.groups[0].proposedConceptId").value(generalId));
    }

    @Test
    void preview_hidesInactiveConcepts_andClosedEnrollments() throws Exception {
        int other = insertGroup("Otro", 3);
        insertConcept(other, null, null);
        enroll(memberId, other, null, LocalDate.of(2022, 1, 1), TODAY);
        deactivate(halfId);
        deactivate(insuranceId);
        deactivate(membershipId);

        preview("2092-03")
                .andExpect(jsonPath("$.membership").value(nullValue()))
                .andExpect(jsonPath("$.groups", hasSize(1)))
                .andExpect(jsonPath("$.groups[0].concepts[*].id", contains(rateId, generalId)))
                .andExpect(jsonPath("$.others[*].id", not(hasItem(insuranceId))));
    }

    @Test
    void preview_tellsWhatCannotBeIssuedInEachMonth_andWhy() throws Exception {
        period(YEAR, 7, LocalDate.of(YEAR, 7, 10));
        int other = insertGroup("Programada", 3, 4, 7);
        insertConcept(other, null, null);
        long scheduled = enroll(memberId, other, null, LocalDate.of(YEAR, 4, 20), LocalDate.of(YEAR, 4, 25));
        issue(body("3", true, group(enrollmentId, halfId), "", null)).andExpect(status().isCreated());

        preview("2092-03,2092-04,2092-07")
                .andExpect(jsonPath("$.periods[0].unavailable.length()").value(3))
                .andExpect(content().json("""
                        {"periods": [
                          {"month": 3, "unavailable": [
                             {"chargeType": "MEMBERSHIP", "enrollmentId": null, "reason": "ALREADY_ISSUED"},
                             {"chargeType": "ACTIVITY", "enrollmentId": %d, "reason": "OUTSIDE_ENROLLMENT"},
                             {"chargeType": "ACTIVITY", "enrollmentId": %d, "reason": "ALREADY_ISSUED"}]},
                          {"month": 4, "unavailable": []},
                          {"month": 7, "unavailable": [
                             {"chargeType": "ACTIVITY", "enrollmentId": %d, "reason": "OUTSIDE_ENROLLMENT"},
                             {"chargeType": "ACTIVITY", "enrollmentId": %d, "reason": "NOT_BILLED_MONTH"}]}]}
                        """.formatted(scheduled, enrollmentId, scheduled, enrollmentId)));
    }

    @Test
    void preview_rejects() throws Exception {
        for (String periods : List.of("2092-13", "marzo", "1999-01", "2092-3")) {
            problem(preview(periods), 400, "VALIDATION_ERROR")
                    .andExpect(jsonPath("$.details.fields", contains("periods")));
        }
        problem(getAs(staff, "/api/members/" + Integer.MAX_VALUE + "/charges/preview"), 404, "MEMBER_NOT_FOUND");
        problem(preview("2093-01"), 409, "YEAR_NOT_OPEN").andExpect(jsonPath("$.details.year").value(2093));
        jdbc.update("UPDATE members SET joined_on = ? WHERE id = ?", Date.valueOf(LocalDate.of(YEAR, 4, 30)), memberId);
        problem(preview("2092-03"), 409, "BEFORE_MEMBER_JOINED")
                .andExpect(jsonPath("$.details.joinedOn").value("2092-04-30"));
        preview("2092-04").andExpect(status().isOk());
        jdbc.update("UPDATE members SET status = 'INACTIVE', left_on = joined_on WHERE id = ?", memberId);
        problem(preview("2092-04"), 409, "MEMBER_INACTIVE");
    }

    // ---- Emisión -------------------------------------------------------------

    @Test
    void issue_emitsEveryConceptOfEveryMonth() throws Exception {
        issue(body("4, 3", true, group(enrollmentId, rateId), "" + insuranceId, null))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$[*].month", contains(3, 3, 3, 4, 4, 4)))
                .andExpect(jsonPath("$[*].chargeType",
                        contains("MEMBERSHIP", "ACTIVITY", "OTHER", "MEMBERSHIP", "ACTIVITY", "OTHER")))
                .andExpect(jsonPath("$[0].description").value("Cuota societaria - Cadete US-48 - Marzo 2092"))
                .andExpect(jsonPath("$[1].id").isNumber())
                .andExpect(jsonPath("$[1].year").value(YEAR))
                .andExpect(jsonPath("$[1].enrollmentId").value(enrollmentId))
                .andExpect(jsonPath("$[1].conceptId").value(rateId))
                .andExpect(jsonPath("$[1].description").value("Vóley US-48 - Sub-14 - Tarifa Cadete - Marzo 2092"))
                .andExpect(jsonPath("$[1].amount").value(9800.0))
                .andExpect(jsonPath("$[1].incomeAccountId").value(groupAccount))
                .andExpect(jsonPath("$[1].billedToPersonId").value(personId))
                .andExpect(jsonPath("$[1].dueDate").value("2092-03-10"))
                .andExpect(jsonPath("$[1].status").value("PENDING"))
                .andExpect(jsonPath("$[2].enrollmentId").value(nullValue()))
                .andExpect(jsonPath("$[2].description").value("Seguro deportivo US-48 - Marzo 2092"));

        List<Map<String, Object>> charges = charges();
        assertThat(charges).hasSize(6).allSatisfy(charge -> assertThat(charge)
                .containsEntry("status", "PENDING")
                .containsEntry("payment_id", null)
                .containsEntry("due_date", null)
                .containsEntry("billed_to_person_id", personId));
        assertThat(charges).extracting(charge -> charge.get("income_account_id"))
                .containsExactly(categoryAccount, groupAccount, otherAccount,
                        categoryAccount, groupAccount, otherAccount);
        assertThat(charges).extracting(charge -> charge.get("amount")).startsWith(
                new BigDecimal("8500.00"), new BigDecimal("9800.00"), new BigDecimal("3200.00"));
    }

    @Test
    void issue_doesNotTouchThePeriod_norAnyOtherMember() throws Exception {
        int neighbor = insertMember(insertPerson("Vecino", LocalDate.of(1980, 1, 1)));
        enroll(neighbor, groupId, null, LocalDate.of(2022, 1, 1), null);
        issue(body("3", true, group(enrollmentId, rateId), "", null)).andExpect(status().isCreated());

        assertThat(jdbc.queryForMap("SELECT status::text, generated_at FROM billing_periods WHERE id = ?", march))
                .containsEntry("status", "OPEN").containsEntry("generated_at", null);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM charges WHERE billing_period_id = ? AND member_id <> ?",
                Integer.class, march, memberId)).isZero();
    }

    @Test
    void issue_worksOnAGeneratedPeriod() throws Exception {
        jdbc.update("UPDATE billing_periods SET status = 'GENERATED', generated_at = now() WHERE id = ?", march);
        issue(body("3", true, "", "", null)).andExpect(status().isCreated());
    }

    @Test
    void issue_usesTodaysPrice_whateverThePeriod() throws Exception {
        price(membershipId, "9000.00", TODAY);
        price(membershipId, "9999.00", TODAY.plusDays(1));
        issue(body("3", true, "", "", null)).andExpect(jsonPath("$[0].amount").value(9000.0));
    }

    @Test
    void issue_skipsWhatIsNotAvailable_monthByMonth() throws Exception {
        period(YEAR, 7, LocalDate.of(YEAR, 7, 10));
        issue(body("3", false, group(enrollmentId, rateId), "", null)).andExpect(status().isCreated());

        // En marzo el grupo ya está emitido, aunque ahora sea otro concepto; en julio no se cobra.
        issue(body("3, 4, 7", true, group(enrollmentId, halfId), "", null))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$[*].month", contains(3, 4, 4, 7)))
                .andExpect(jsonPath("$[*].chargeType",
                        contains("MEMBERSHIP", "MEMBERSHIP", "ACTIVITY", "MEMBERSHIP")));
        problem(issue(body("3, 4, 7", true, group(enrollmentId, halfId), "", null)), 409, "NOTHING_TO_ISSUE");
    }

    @Test
    void issue_onlyBetweenTheEnrollmentAndItsScheduledEnd_bothMonthsIncluded() throws Exception {
        for (int month : new int[]{5, 6}) {
            period(YEAR, month, LocalDate.of(YEAR, month, 10));
        }
        jdbc.update("UPDATE enrollments SET enrolled_on = ?, ended_on = ? WHERE id = ?",
                Date.valueOf(LocalDate.of(YEAR, 4, 30)), Date.valueOf(LocalDate.of(YEAR, 5, 1)), enrollmentId);
        issue(body("3, 4, 5, 6", false, group(enrollmentId, rateId), "", null))
                .andExpect(jsonPath("$[*].month", contains(4, 5)));
    }

    /** Se fue y volvió en el mismo mes: la inscripción es otra, pero el grupo ya está cobrado. */
    @Test
    void issue_countsTheGroup_notTheEnrollment() throws Exception {
        issue(body("3", false, group(enrollmentId, rateId), "", null)).andExpect(status().isCreated());
        jdbc.update("UPDATE enrollments SET ended_on = ? WHERE id = ?", Date.valueOf(TODAY), enrollmentId);
        long second = enroll(memberId, groupId, null, TODAY, null);

        preview("2092-03").andExpect(jsonPath("$.periods[0].unavailable[0].reason").value("ALREADY_ISSUED"));
        problem(issue(body("3", false, group(second, halfId), "", null)), 409, "NOTHING_TO_ISSUE");
    }

    @Test
    void issue_aCancelledCharge_canBeIssuedAgain() throws Exception {
        issue(body("3", true, group(enrollmentId, rateId), "", null)).andExpect(status().isCreated());
        jdbc.update("UPDATE charges SET status = 'CANCELLED', cancelled_on = ? WHERE member_id = ?",
                Date.valueOf(TODAY), memberId);
        preview("2092-03").andExpect(jsonPath("$.periods[0].unavailable", empty()));
        issue(body("3", true, group(enrollmentId, halfId), "", null))
                .andExpect(status().isCreated()).andExpect(jsonPath("$", hasSize(2)));
    }

    @Test
    void issue_sporadics_canRepeat_andDoNotLookAtTheBillingMonths() throws Exception {
        period(YEAR, 7, LocalDate.of(YEAR, 7, 10));
        issue(body("7", false, "", "" + insuranceId, null)).andExpect(status().isCreated());
        issue(body("7", false, "", "" + insuranceId, null)).andExpect(status().isCreated());
        assertThat(charges()).hasSize(2);
    }

    @Test
    void issue_theOwnDueDate_appliesOnlyToPastDueMonths() throws Exception {
        jdbc.update("UPDATE billing_periods SET due_date = ? WHERE id = ?", Date.valueOf(PAST), march);
        issue(body("3, 4", true, "", "" + insuranceId, "2026-11-12"))
                .andExpect(jsonPath("$[*].dueDate",
                        contains("2026-11-12", "2026-11-12", "2092-04-10", "2092-04-10")));
        assertThat(charges()).extracting(charge -> charge.get("due_date")).containsExactly(
                Date.valueOf("2026-11-12"), Date.valueOf("2026-11-12"), null, null);
    }

    @Test
    void issue_aMinor_isBilledToThePrimaryGuardian() throws Exception {
        int mother = insertPerson("Madre", LocalDate.of(1980, 1, 1));
        jdbc.update("INSERT INTO member_guardians (member_id, guardian_person_id, is_primary) VALUES (?, ?, true)",
                memberId, mother);
        // Cumple 18 mañana: en UTC ya los tendría.
        jdbc.update("UPDATE people SET birth_date = ? WHERE id = ?",
                Date.valueOf(TODAY.plusDays(1).minusYears(18)), personId);
        issue(body("3", true, "", "", null)).andExpect(jsonPath("$[0].billedToPersonId").value(mother));
        jdbc.update("UPDATE people SET birth_date = ? WHERE id = ?", Date.valueOf(TODAY.minusYears(18)), personId);
        issue(body("4", true, "", "", null)).andExpect(jsonPath("$[0].billedToPersonId").value(personId));
    }

    @Test
    void issue_aLongName_isCutButKeepsThePeriod() throws Exception {
        jdbc.update("UPDATE disciplines SET name = ? WHERE id = ?", "D".repeat(60), disciplineId);
        jdbc.update("UPDATE discipline_groups SET name = ? WHERE id = ?", "G".repeat(60), groupId);
        issue(body("3", false, group(enrollmentId, rateId), "", null)).andExpect(status().isCreated());
        assertThat((String) charges().getFirst().get("description")).hasSize(120).endsWith("G… - Marzo 2092");
    }

    // ---- Rechazos ------------------------------------------------------------

    @Test
    void issue_invalidRequests() throws Exception {
        problem(issue("{}"), 400, "VALIDATION_ERROR").andExpect(jsonPath("$.details.fields",
                contains("periods", "membership", "groups", "otherConceptIds")));
        invalid(body("", true, "", "", null), "periods");
        invalid(body("13", true, "", "", null), "periods");
        invalid(body("3, 3", true, "", "", null), "periods");
        invalid(body("3", true, "", insuranceId + "," + insuranceId, null), "otherConceptIds");
        invalid(body("3", true, group(enrollmentId, rateId) + "," + group(enrollmentId, halfId), "", null), "groups");
        assertThat(charges()).isEmpty();
    }

    @Test
    void issue_whatDoesNotBelongToTheMember_isInvalid() throws Exception {
        int neighbor = insertMember(insertPerson("Vecino", LocalDate.of(1980, 1, 1)));
        long foreign = enroll(neighbor, groupId, null, LocalDate.of(2022, 1, 1), null);
        int otherGroup = insertGroup("Otro", 3);
        int otherGroupConcept = insertConcept(otherGroup, null, null);

        invalid(body("3", false, group(foreign, rateId), "", null), "groups");
        invalid(body("3", false, group(enrollmentId, otherGroupConcept), "", null), "groups");
        invalid(body("3", false, group(enrollmentId, insuranceId), "", null), "groups");
        invalid(body("3", false, "", "" + rateId, null), "otherConceptIds");
        invalid(body("3", false, "", "" + Integer.MAX_VALUE, null), "otherConceptIds");
        jdbc.update("UPDATE enrollments SET ended_on = ? WHERE id = ?", Date.valueOf(TODAY), enrollmentId);
        invalid(body("3", false, group(enrollmentId, rateId), "", null), "groups");
        deactivate(membershipId);
        invalid(body("3", true, "", "", null), "membership");
    }

    @Test
    void issue_memberAndPeriodProblems() throws Exception {
        problem(postAs(staff, "/api/members/" + Integer.MAX_VALUE + "/charges", body("3", true, "", "", null)),
                404, "MEMBER_NOT_FOUND");
        problem(issue(body("3, 12", true, "", "", null)), 409, "YEAR_NOT_OPEN")
                .andExpect(jsonPath("$.details.year").value(YEAR));
        jdbc.update("UPDATE members SET joined_on = ? WHERE id = ?", Date.valueOf(LocalDate.of(YEAR, 4, 1)), memberId);
        problem(issue(body("3, 4", true, "", "", null)), 409, "BEFORE_MEMBER_JOINED")
                .andExpect(jsonPath("$.details.joinedOn").value("2092-04-01"));
        jdbc.update("UPDATE members SET status = 'INACTIVE', left_on = joined_on WHERE id = ?", memberId);
        jdbc.update("UPDATE enrollments SET ended_on = ? WHERE id = ?", Date.valueOf(TODAY), enrollmentId);
        // La baja cerró la inscripción, pero lo que hay que informar es la baja.
        problem(issue(body("12", true, group(enrollmentId, rateId), "", null)), 409, "MEMBER_INACTIVE");
        assertThat(charges()).isEmpty();
    }

    @Test
    void issue_inactiveConcepts_goBeforeZeroPrices_andThoseBeforeMissingData() throws Exception {
        int noPrice = insertOther("US48SIN", "Sin precio US-48", otherAccount);
        int free = insertOther("US48GRA", "Gratis US-48", otherAccount);
        price(free, "0.00", TODAY);
        deactivate(halfId);
        String others = noPrice + "," + free;

        problem(issue(body("3", false, group(enrollmentId, halfId), others, null)), 409, "CONCEPT_INACTIVE")
                .andExpect(jsonPath("$.details.conceptId").value(halfId));
        problem(issue(body("3", true, "", others, null)), 409, "ZERO_PRICE")
                .andExpect(jsonPath("$.details.conceptId").value(free));
        problem(issue(body("3", true, "", "" + noPrice, null)), 409, "MISSING_BILLING_DATA")
                .andExpect(jsonPath("$.details.missing", hasSize(1)));
        assertThat(charges()).isEmpty();
    }

    @Test
    void issue_reportsEverythingThatIsMissing_andEmitsNothing() throws Exception {
        jdbc.update("DELETE FROM concept_prices WHERE concept_id = ?", rateId);
        price(rateId, "1.00", TODAY.plusDays(1));
        jdbc.update("UPDATE discipline_groups SET income_account_id = NULL WHERE id = ?", groupId);
        jdbc.update("UPDATE accounts SET is_active = false WHERE id = ?", otherAccount);
        jdbc.update("UPDATE people SET birth_date = DATE '2015-01-01' WHERE id = ?", personId);

        problem(issue(body("3, 4", true, group(enrollmentId, rateId), "" + insuranceId, null)),
                409, "MISSING_BILLING_DATA")
                .andExpect(content().json("""
                        {"details": {"missing": [
                           {"reason": "NO_PRICE", "conceptId": %1$d},
                           {"reason": "NO_ACCOUNT", "conceptId": %1$d},
                           {"reason": "NO_ACCOUNT", "conceptId": %2$d},
                           {"reason": "NO_GUARDIAN", "conceptId": null}]}}
                        """.formatted(rateId, insuranceId)));
        assertThat(charges()).isEmpty();
    }

    @Test
    void issue_whatIsMissingInSomethingNotSelected_doesNotMatter() throws Exception {
        jdbc.update("DELETE FROM concept_prices WHERE concept_id IN (?, ?)", rateId, insuranceId);
        issue(body("3", true, "", "", null)).andExpect(status().isCreated()).andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void issue_nothingSelected() throws Exception {
        problem(issue(body("3", false, "", "", null)), 409, "NOTHING_TO_ISSUE");
    }

    // ---- Permisos ------------------------------------------------------------

    @Test
    void theAdministratorCanIssue() throws Exception {
        MockHttpSession admin = login("ADMIN");
        getAs(admin, "/api/billing-periods?year=" + YEAR).andExpect(status().isOk());
        getAs(admin, url() + "/preview?periods=2092-03").andExpect(status().isOk());
        postAs(admin, url(), body("3", true, "", "", null)).andExpect(status().isCreated());
    }

    @ParameterizedTest
    @ValueSource(strings = {"ACCOUNTANT", "GATEKEEPER", "TEACHER", "MEMBER", "COLLECTOR"})
    void otherRoles_areForbidden(String role) throws Exception {
        MockHttpSession session = login(role);
        if (role.equals("ACCOUNTANT")) {
            // Ve los períodos para filtrar los cargos (US-45).
            getAs(session, "/api/billing-periods?year=" + YEAR).andExpect(status().isOk());
        } else {
            problem(getAs(session, "/api/billing-periods?year=" + YEAR), 403, "FORBIDDEN");
        }
        problem(getAs(session, url() + "/preview?periods=2092-03"), 403, "FORBIDDEN");
        problem(postAs(session, url(), body("3", true, "", "", null)), 403, "FORBIDDEN");
        assertThat(charges()).isEmpty();
    }

    @Test
    void withoutSession_isUnauthenticated() throws Exception {
        problem(mvc.perform(get("/api/billing-periods?year=" + YEAR)), 401, "UNAUTHENTICATED");
        problem(mvc.perform(get(url() + "/preview")), 401, "UNAUTHENTICATED");
        problem(postAs(null, url(), body("3", true, "", "", null)), 401, "UNAUTHENTICATED");
    }

    // ---- Ayudas --------------------------------------------------------------

    private String url() {
        return "/api/members/" + memberId + "/charges";
    }

    private ResultActions preview(String periods) throws Exception {
        return getAs(staff, url() + "/preview?periods=" + periods);
    }

    private ResultActions issue(String body) throws Exception {
        return postAs(staff, url(), body);
    }

    private void invalid(String body, String field) throws Exception {
        problem(issue(body), 400, "VALIDATION_ERROR").andExpect(jsonPath("$.details.fields", contains(field)));
    }

    /** Cada pedido lee de la base: la sesión de Hibernate dura lo que la transacción del test. */
    private ResultActions getAs(MockHttpSession session, String url) throws Exception {
        entityManager.clear();
        return mvc.perform(get(url).session(session));
    }

    private ResultActions postAs(MockHttpSession session, String url, String body) throws Exception {
        entityManager.clear();
        Cookie xsrf = mvc.perform(get("/api/auth/me")).andReturn().getResponse().getCookie("XSRF-TOKEN");
        var request = post(url).cookie(xsrf).header("X-XSRF-TOKEN", xsrf.getValue())
                .contentType(MediaType.APPLICATION_JSON).content(body);
        return mvc.perform(session == null ? request : request.session(session));
    }

    /** @param months los de 2092, separados por comas */
    private static String body(String months, boolean membership, String groups, String others, String dueDate) {
        String periods = months.isEmpty() ? "" : Arrays.stream(months.split(","))
                .map(month -> "{\"year\": %d, \"month\": %s}".formatted(YEAR, month.strip()))
                .collect(Collectors.joining(","));
        return """
                {"periods": [%s], "membership": %s, "groups": [%s], "otherConceptIds": [%s], "dueDate": %s}
                """.formatted(periods, membership, groups, others, dueDate == null ? null : "\"" + dueDate + "\"");
    }

    private static String group(long enrollmentId, int conceptId) {
        return "{\"enrollmentId\": %d, \"conceptId\": %d}".formatted(enrollmentId, conceptId);
    }

    private static ResultActions problem(ResultActions result, int status, String code) throws Exception {
        return result.andExpect(status().is(status))
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.code").value(code));
    }

    private List<Map<String, Object>> charges() {
        return jdbc.queryForList("""
                SELECT status::text AS status, payment_id, due_date, billed_to_person_id, income_account_id, amount,
                       description
                FROM charges WHERE member_id = ? ORDER BY id
                """, memberId);
    }

    private MockHttpSession login(String role) throws Exception {
        String email = "us48." + role.toLowerCase() + "@test.com";
        int person = insertId("INSERT INTO people (first_name, last_name) VALUES ('Usuario', ?)", role);
        int user = insertId("INSERT INTO users (person_id, email, password_hash) VALUES (?, ?, ?)",
                person, email, passwordEncoder.encode(PASSWORD));
        jdbc.update("INSERT INTO user_roles (user_id, role) VALUES (?, ?::user_role)", user, role);
        Cookie xsrf = mvc.perform(get("/api/auth/me")).andReturn().getResponse().getCookie("XSRF-TOKEN");
        return (MockHttpSession) mvc.perform(post("/api/auth/login")
                        .cookie(xsrf)
                        .header("X-XSRF-TOKEN", xsrf.getValue())
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("email", email)
                        .param("password", PASSWORD))
                .andExpect(status().isNoContent())
                .andReturn().getRequest().getSession(false);
    }

    private int insertId(String sql, Object... params) {
        return jdbc.queryForObject(sql + " RETURNING id", Integer.class, params);
    }

    private int insertAccount(String number) {
        return insertId("""
                INSERT INTO accounts (number_code, name, account_type, is_postable)
                VALUES (?, 'Ingresos US-48', 'INCOME', true)""", number);
    }

    private int insertPerson(String firstName, LocalDate birthDate) {
        return insertId("INSERT INTO people (first_name, last_name, birth_date) VALUES (?, 'US-48', ?)",
                firstName, Date.valueOf(birthDate));
    }

    private int insertMember(int person) {
        return insertId("""
                INSERT INTO members (person_id, member_number, member_category_id, status, joined_on)
                VALUES (?, ?, ?, 'ACTIVE', DATE '2020-01-20')""", person, nextNumber++, categoryId);
    }

    private int insertGroup(String name, int... months) {
        int id = insertId("INSERT INTO discipline_groups (discipline_id, name, income_account_id) VALUES (?, ?, ?)",
                disciplineId, name, groupAccount);
        for (int month : months) {
            jdbc.update("INSERT INTO group_billing_months (discipline_group_id, month) VALUES (?, ?)", id, month);
        }
        return id;
    }

    /** Sin nombre es el general, por defecto. */
    private int insertConcept(int group, String name, Integer category) {
        return insertId("""
                INSERT INTO billable_concepts (charge_type, discipline_group_id, name, member_category_id, is_default)
                VALUES ('ACTIVITY', ?, ?, ?, ?)""", group, name, category, name == null);
    }

    private int insertOther(String code, String name, int account) {
        return insertId("""
                INSERT INTO billable_concepts (charge_type, code, name, income_account_id)
                VALUES ('OTHER', ?, ?, ?)""", code, name, account);
    }

    private void price(int concept, String amount, LocalDate from) {
        jdbc.update("INSERT INTO concept_prices (concept_id, amount, valid_from) VALUES (?, ?, ?)",
                concept, new BigDecimal(amount), Date.valueOf(from));
    }

    private void deactivate(int concept) {
        jdbc.update("UPDATE billable_concepts SET is_active = false WHERE id = ?", concept);
    }

    private long enroll(int member, int group, Integer concept, LocalDate from, LocalDate to) {
        return insertId("""
                INSERT INTO enrollments (member_id, discipline_group_id, concept_id, enrolled_on, ended_on)
                VALUES (?, ?, ?, ?, ?)""", member, group, concept, Date.valueOf(from),
                to == null ? null : Date.valueOf(to));
    }

    private int period(int year, int month, LocalDate dueDate) {
        return insertId("INSERT INTO billing_periods (year, month, due_date) VALUES (?, ?, ?)",
                year, month, Date.valueOf(dueDate));
    }
}
