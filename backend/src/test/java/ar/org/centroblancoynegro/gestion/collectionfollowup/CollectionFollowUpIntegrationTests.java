package ar.org.centroblancoynegro.gestion.collectionfollowup;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * US-83: seguir la cartera y los resultados de los cobradores. Corre contra la base
 * de tests; cada test se deshace al terminar. El reloj está fijo en las 23:30 del
 * 31/07/2093 en Argentina, que en UTC ya es agosto.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CollectionFollowUpIntegrationTests {

    private static final String PASSWORD = "Prueba2026";
    private static final Instant NOW = Instant.parse("2093-08-01T02:30:00Z");
    private static final String URL = "/api/collection-follow-up";
    private static final String VISITS = URL + "/visits";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder passwordEncoder;

    @MockitoBean
    Clock clock;

    private int accountId;
    private int cashId;
    private int methodId;
    private int categoryId;
    private int conceptId;
    private int ibanezAccount;
    private int ibanez;
    private int quiroga;
    private int alvarez;
    private int nextNumber = 940000;
    private int nextReceipt = 1;
    private MockHttpSession staff;

    @BeforeEach
    void setUp() throws Exception {
        when(clock.instant()).thenReturn(NOW);
        when(clock.getZone()).thenReturn(ZoneId.of("UTC"));
        when(clock.withZone(any())).thenAnswer(call -> Clock.fixed(NOW, call.getArgument(0)));
        accountId = insert("SELECT id FROM accounts WHERE is_postable ORDER BY id LIMIT 1");
        cashId = financialAccount("Caja US-83", "CASH");
        methodId = insert("INSERT INTO payment_methods (code, name) VALUES ('US83', 'Medio US-83') RETURNING id");
        categoryId = insert("INSERT INTO member_categories (name) VALUES ('Activo US-83') RETURNING id");
        conceptId = insert("""
                INSERT INTO billable_concepts (code, name, charge_type, is_default) VALUES ('US83', 'Varios US-83', 'OTHER', false)
                RETURNING id
                """);
        ibanezAccount = financialAccount("Cobranza Ibáñez", "TO_SETTLE");
        ibanez = collector("Carlos", "Ibáñez", ibanezAccount, true);
        quiroga = collector("Ramón Alberto", "Quiroga", financialAccount("Cobranza Quiroga", "TO_SETTLE"), false);
        alvarez = collector("Lorena", "Álvarez", financialAccount("Cobranza Álvarez", "TO_SETTLE"), true);
        staff = login("STAFF");
    }

    // ---- Resumen por cobrador ------------------------------------------------------

    /**
     * Cuenta cada resultado y suma los recibos de las visitas cobradas. Lo sin rendir es
     * el saldo de la cuenta: los cobros menos lo que ya rindió, no la suma de las visitas.
     */
    @Test
    void summaries_countEachResultAndShowTodaysBalance() throws Exception {
        int acosta = member("Nélida Rosa", "Acosta", "351 612-4480");
        int fernandez = member("Oscar Raúl", "Fernández", null);
        int medina = member("Jorge Daniel", "Medina", null);
        int romero = member("Silvia Graciela", "Romero", null);
        int luna = member("Ricardo Omar", "Luna", null);
        int benitez = member("Marta Susana", "Benítez", null);
        int sosa = member("Juan", "Sosa", null);
        long acostaCharge = charge(acosta, 7, "18000");
        int receipt = pay(ibanezAccount, "2093-07-04", "18000", acostaCharge);
        visit(ibanez, acosta, 7, "COLLECTED", "2093-07-04", null, receipt);
        visit(ibanez, fernandez, 7, "ALREADY_PAID", "2093-07-04", null, null);
        visit(ibanez, medina, 7, "WILL_PAY_LATER", "2093-07-06", "Paga el viernes", null);
        visit(ibanez, romero, 7, "NOT_HOME", "2093-07-06", null, null);
        visit(ibanez, luna, 7, "REFUSED", "2093-07-07", null, null);
        visit(ibanez, benitez, 7, "MOVED", "2093-07-07", null, null);
        visit(ibanez, sosa, 7, "PENDING", null, null, null);
        // Lo de otro mes no cuenta en el resumen, pero sí en el saldo de la cuenta.
        long older = charge(sosa, 6, "5000");
        visit(ibanez, member("Ana", "Paz", null), 6, "COLLECTED", "2093-06-10", null,
                pay(ibanezAccount, "2093-06-10", "5000", older));
        transfer(ibanezAccount, cashId, "2093-07-20", "3000");
        visit(quiroga, member("Liliana", "Gómez", null), 7, "PENDING", null, null, null);

        mvc.perform(get(URL).session(staff)).andExpect(status().isOk()).andExpect(content().json("""
                {
                  "month": "2093-07",
                  "collectors": [
                    { "collector": { "id": %d, "name": "Ibáñez, Carlos", "isActive": true },
                      "assigned": 7, "pending": 1, "collected": 1, "collectedAmount": 18000.00,
                      "alreadyPaid": 1, "willPayLater": 1, "notHome": 1, "refused": 1, "moved": 1,
                      "unrendered": 20000.00 },
                    { "collector": { "id": %d, "name": "Quiroga, Ramón Alberto", "isActive": false },
                      "assigned": 1, "pending": 1, "collected": 0, "collectedAmount": 0,
                      "alreadyPaid": 0, "willPayLater": 0, "notHome": 0, "refused": 0, "moved": 0,
                      "unrendered": 0.00 }
                  ]
                }
                """.formatted(ibanez, quiroga), JsonCompareMode.STRICT));
    }

    /** Ordenados por nombre sin importar tildes; un cobrador sin cartera en el mes no figura. */
    @Test
    void summaries_onlyCollectorsWithPortfolioInTheMonth_byName() throws Exception {
        visit(quiroga, member("Liliana", "Gómez", null), 7, "PENDING", null, null, null);
        visit(ibanez, member("Raúl", "Gómez", null), 7, "PENDING", null, null, null);
        visit(alvarez, member("Andrés", "Paz", null), 7, "PENDING", null, null, null);
        visit(alvarez, member("Rita", "Paz", null), 6, "PENDING", null, null, null);

        mvc.perform(get(URL).param("month", "2093-07").session(staff))
                .andExpect(jsonPath("$.collectors[*].collector.name",
                        contains("Álvarez, Lorena", "Ibáñez, Carlos", "Quiroga, Ramón Alberto")));
        mvc.perform(get(URL).param("month", "2093-06").session(staff))
                .andExpect(jsonPath("$.month").value("2093-06"))
                .andExpect(jsonPath("$.collectors[*].collector.name", contains("Álvarez, Lorena")));
        mvc.perform(get(URL).param("month", "2093-05").session(staff))
                .andExpect(jsonPath("$.collectors", empty()));
    }

    /** Un mes pasado muestra los resultados como quedaron, pero lo sin rendir es el de hoy. */
    @Test
    void pastMonth_keepsResultsButUnrenderedIsToday() throws Exception {
        int paz = member("Ana", "Paz", null);
        long june = charge(paz, 6, "5000");
        visit(ibanez, paz, 6, "COLLECTED", "2093-06-10", null, pay(ibanezAccount, "2093-06-10", "5000", june));
        long july = charge(member("Juan", "Sosa", null), 7, "7000");
        pay(ibanezAccount, "2093-07-10", "7000", july);

        mvc.perform(get(URL).param("month", "2093-06").session(staff))
                .andExpect(jsonPath("$.collectors[0].collected").value(1))
                .andExpect(jsonPath("$.collectors[0].collectedAmount").value(5000.00))
                .andExpect(jsonPath("$.collectors[0].unrendered").value(12000.00));
    }

    // ---- Visitas ------------------------------------------------------------------------

    /**
     * Las pendientes primero y después las demás, cada grupo por apellido y nombre. La
     * deuda es la de hoy, de cualquier período: no suma lo pagado ni lo anulado.
     */
    @Test
    void visits_detailOrderAndDebt() throws Exception {
        int acosta = member("Nélida Rosa", "Acosta", "351 612-4480");
        int benitez = member("Marta Susana", "Benítez", "351 619-5543");
        int alvarezMember = member("Pablo Martín", "Álvarez", null);
        int sanchez = member("Carina Andrea", "Sánchez", null);
        long acostaCharge = charge(acosta, 7, "18000");
        charge(acosta, 5, "1500.50");
        int receipt = pay(ibanezAccount, "2093-07-04", "18000", acostaCharge);
        charge(benitez, 6, "6000");
        charge(benitez, 7, "7200");
        long cancelled = charge(benitez, 4, "999");
        jdbc.update("UPDATE charges SET status = 'CANCELLED', cancelled_on = DATE '2093-07-01' WHERE id = ?",
                cancelled);
        charge(alvarezMember, 7, "12000");
        long collectedVisit = visit(ibanez, acosta, 7, "COLLECTED", "2093-07-04", null, receipt);
        long benitezVisit = visit(ibanez, benitez, 7, "PENDING", null, "Se anuló el cobro, volver a pasar", null);
        long alvarezVisit = visit(ibanez, alvarezMember, 7, "PENDING", null, null, null);
        long sanchezVisit = visit(ibanez, sanchez, 7, "ALREADY_PAID", "2093-07-05", null, null);
        visit(quiroga, member("Liliana", "Gómez", null), 7, "PENDING", null, null, null);

        mvc.perform(get(VISITS).param("collectorId", String.valueOf(ibanez)).session(staff))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {
                          "month": "2093-07",
                          "items": [
                            { "id": %1$d, "collector": { "id": %5$d, "name": "Ibáñez, Carlos" },
                              "member": { "id": %6$d, "memberNumber": %7$d, "name": "Álvarez, Pablo Martín",
                                          "phone": null },
                              "debt": 12000.00, "result": "PENDING", "visitedOn": null, "notes": null,
                              "payment": null },
                            { "id": %2$d, "collector": { "id": %5$d, "name": "Ibáñez, Carlos" },
                              "member": { "id": %8$d, "memberNumber": %9$d, "name": "Benítez, Marta Susana",
                                          "phone": "351 619-5543" },
                              "debt": 13200.00, "result": "PENDING", "visitedOn": null,
                              "notes": "Se anuló el cobro, volver a pasar", "payment": null },
                            { "id": %3$d, "collector": { "id": %5$d, "name": "Ibáñez, Carlos" },
                              "member": { "id": %10$d, "memberNumber": %11$d, "name": "Acosta, Nélida Rosa",
                                          "phone": "351 612-4480" },
                              "debt": 1500.50, "result": "COLLECTED", "visitedOn": "2093-07-04", "notes": null,
                              "payment": { "id": %12$d, "receiptNumber": "C-US83-1", "amount": 18000.00 } },
                            { "id": %4$d, "collector": { "id": %5$d, "name": "Ibáñez, Carlos" },
                              "member": { "id": %13$d, "memberNumber": %14$d, "name": "Sánchez, Carina Andrea",
                                          "phone": null },
                              "debt": 0, "result": "ALREADY_PAID", "visitedOn": "2093-07-05", "notes": null,
                              "payment": null }
                          ]
                        }
                        """.formatted(alvarezVisit, benitezVisit, collectedVisit, sanchezVisit, ibanez,
                        alvarezMember, number(alvarezMember), benitez, number(benitez), acosta, number(acosta),
                        receipt, sanchez, number(sanchez)), JsonCompareMode.STRICT));
    }

    @Test
    void visits_filterByResults() throws Exception {
        visit(ibanez, member("Jorge", "Medina", "351 644-2091"), 7, "WILL_PAY_LATER", "2093-07-06", null, null);
        visit(ibanez, member("Silvia", "Romero", "351 578-3326"), 7, "NOT_HOME", "2093-07-06", null, null);
        visit(ibanez, member("Ricardo", "Luna", null), 7, "REFUSED", "2093-07-06", null, null);
        visit(ibanez, member("Pablo", "Álvarez", null), 7, "PENDING", null, null, null);

        mvc.perform(get(VISITS).param("collectorId", String.valueOf(ibanez))
                        .param("results", "WILL_PAY_LATER,NOT_HOME").session(staff))
                .andExpect(jsonPath("$.items[*].member.name", contains("Medina, Jorge", "Romero, Silvia")))
                .andExpect(jsonPath("$.items[*].member.phone", contains("351 644-2091", "351 578-3326")));
        mvc.perform(get(VISITS).param("collectorId", String.valueOf(ibanez))
                        .param("results", "COLLECTED").session(staff))
                .andExpect(jsonPath("$.items", empty()));
    }

    /** Sin cobrador, busca entre las visitas de todos; por nombre sin tildes o por número de socio. */
    @Test
    void visits_searchAcrossCollectors() throws Exception {
        int raul = member("Raúl Esteban", "Gómez", null);
        int liliana = member("Liliana Beatriz", "Gómez", null);
        visit(ibanez, raul, 7, "PENDING", null, null, null);
        visit(quiroga, liliana, 7, "NOT_HOME", "2093-07-08", null, null);
        visit(alvarez, member("Andrés", "Paz", null), 7, "PENDING", null, null, null);
        visit(alvarez, member("Rita", "Gómez", null), 6, "PENDING", null, null, null);

        mvc.perform(get(VISITS).param("search", "gomez").session(staff))
                .andExpect(jsonPath("$.items[*].member.name",
                        contains("Gómez, Raúl Esteban", "Gómez, Liliana Beatriz")))
                .andExpect(jsonPath("$.items[*].collector.name", contains("Ibáñez, Carlos", "Quiroga, Ramón Alberto")));
        mvc.perform(get(VISITS).param("search", "Gómez, Lili").session(staff))
                .andExpect(jsonPath("$.items[*].member.name", contains("Gómez, Liliana Beatriz")));
        mvc.perform(get(VISITS).param("search", String.valueOf(number(raul))).session(staff))
                .andExpect(jsonPath("$.items[*].member.name", contains("Gómez, Raúl Esteban")));
        mvc.perform(get(VISITS).param("search", "gomez").param("results", "NOT_HOME").session(staff))
                .andExpect(jsonPath("$.items[*].member.name", contains("Gómez, Liliana Beatriz")));
        mvc.perform(get(VISITS).param("search", "100%_").session(staff))
                .andExpect(jsonPath("$.items", empty()));
    }

    /** Un cobrador que existe pero no tuvo cartera ese mes: lista vacía, no un error. */
    @Test
    void visits_collectorWithoutPortfolio_isEmpty() throws Exception {
        mvc.perform(get(VISITS).param("collectorId", String.valueOf(alvarez)).param("month", "2093-01")
                        .session(staff))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.month").value("2093-01"))
                .andExpect(jsonPath("$.items", empty()));
    }

    // ---- Rechazos ------------------------------------------------------------------------

    @Test
    void invalidMonthOrResults_areRejected() throws Exception {
        invalid(get(URL).param("month", "2093-13"), "month");
        invalid(get(URL).param("month", "julio"), "month");
        invalid(get(VISITS).param("month", "2093-7"), "month");
        invalid(get(VISITS).param("results", "COLLECTED,LOST"), "results");
        invalid(get(VISITS).param("results", "collected"), "results");
        invalid(get(VISITS).param("month", "x").param("results", "LOST"), "month", "results");
        invalid(get(VISITS).param("collectorId", "abc"), "collectorId");
    }

    @Test
    void unknownCollector_isNotFound() throws Exception {
        mvc.perform(get(VISITS).param("collectorId", "999999999").session(staff))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.code").value("COLLECTOR_NOT_FOUND"));
    }

    // ---- No escribe nada ----------------------------------------------------------------

    @Test
    void consulting_changesNothing() throws Exception {
        int acosta = member("Nélida", "Acosta", null);
        long charge = charge(acosta, 7, "18000");
        visit(ibanez, acosta, 7, "COLLECTED", "2093-07-04", null, pay(ibanezAccount, "2093-07-04", "18000", charge));
        visit(ibanez, member("Ricardo", "Luna", null), 7, "PENDING", null, "Volver", null);
        String assignments = "SELECT row_to_json(a)::text FROM collection_assignments a ORDER BY id";
        String payments = "SELECT row_to_json(p)::text FROM payments p ORDER BY id";
        String charges = "SELECT row_to_json(c)::text FROM charges c ORDER BY id";
        List<String> assignmentsBefore = jdbc.queryForList(assignments, String.class);
        List<String> paymentsBefore = jdbc.queryForList(payments, String.class);
        List<String> chargesBefore = jdbc.queryForList(charges, String.class);

        mvc.perform(get(URL).session(staff)).andExpect(status().isOk());
        mvc.perform(get(VISITS).param("collectorId", String.valueOf(ibanez)).param("results", "PENDING")
                .session(staff)).andExpect(status().isOk());
        mvc.perform(get(VISITS).param("search", "luna").session(staff)).andExpect(status().isOk());

        assertThat(jdbc.queryForList(assignments, String.class)).isEqualTo(assignmentsBefore);
        assertThat(jdbc.queryForList(payments, String.class)).isEqualTo(paymentsBefore);
        assertThat(jdbc.queryForList(charges, String.class)).isEqualTo(chargesBefore);
    }

    // ---- Permisos ------------------------------------------------------------------------

    @Test
    void admin_canSee() throws Exception {
        MockHttpSession admin = login("ADMIN");
        for (String url : List.of(URL, VISITS)) {
            mvc.perform(get(url).session(admin)).andExpect(status().isOk());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"GATEKEEPER", "TEACHER", "MEMBER", "ACCOUNTANT", "COLLECTOR"})
    void otherRoles_areForbidden(String role) throws Exception {
        MockHttpSession session = login(role);
        for (String url : List.of(URL, VISITS)) {
            mvc.perform(get(url).session(session))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        }
    }

    @Test
    void withoutSession_isUnauthenticated() throws Exception {
        for (String url : List.of(URL, VISITS)) {
            mvc.perform(get(url))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        }
    }

    // ---- Ayudas --------------------------------------------------------------------------

    private void invalid(MockHttpServletRequestBuilder request, String... fields) throws Exception {
        ResultActions result = mvc.perform(request.session(staff));
        result.andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.details.fields", contains(fields)));
    }

    private int insert(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    private int financialAccount(String name, String type) {
        return insert("""
                INSERT INTO financial_accounts (name, account_type, account_id) VALUES (?, ?::financial_account_type, ?)
                RETURNING id
                """, name, type, accountId);
    }

    private int person(String firstName, String lastName, String phone) {
        return insert("INSERT INTO people (first_name, last_name, phone) VALUES (?, ?, ?) RETURNING id",
                firstName, lastName, phone);
    }

    private int collector(String firstName, String lastName, int financialAccountId, boolean active) {
        return insert("""
                INSERT INTO collectors (person_id, financial_account_id, is_active) VALUES (?, ?, ?) RETURNING id
                """, person(firstName, lastName, null), financialAccountId, active);
    }

    private int member(String firstName, String lastName, String phone) {
        return insert("""
                INSERT INTO members (person_id, member_number, member_category_id, status, joined_on)
                VALUES (?, ?, ?, 'ACTIVE', DATE '2020-01-01') RETURNING id
                """, person(firstName, lastName, phone), ++nextNumber, categoryId);
    }

    private int number(int memberId) {
        return insert("SELECT member_number FROM members WHERE id = ?", memberId);
    }

    private int period(int month) {
        jdbc.update("""
                INSERT INTO billing_periods (year, month, due_date) VALUES (2093, ?, make_date(2093, ?, 10))
                ON CONFLICT DO NOTHING
                """, month, month);
        return insert("SELECT id FROM billing_periods WHERE year = 2093 AND month = ?", month);
    }

    /** Un cargo pendiente del socio en ese mes de 2093. */
    private long charge(int memberId, int month, String amount) {
        return jdbc.queryForObject("""
                INSERT INTO charges (billing_period_id, member_id, billed_to_person_id, charge_type, concept_id,
                                     description, amount, income_account_id)
                VALUES (?, ?, (SELECT person_id FROM members WHERE id = ?), 'OTHER', ?, 'Cargo US-83', ?::numeric, ?)
                RETURNING id
                """, Long.class, period(month), memberId, memberId, conceptId, amount, accountId);
    }

    /** Un recibo contra la cuenta indicada, que cubre los cargos. */
    private int pay(int financialAccountId, String paidOn, String amount, long... charges) {
        int payment = insert("""
                INSERT INTO payments (receipt_number, payment_method_id, financial_account_id, paid_on, total_amount)
                VALUES (?, ?, ?, ?, ?::numeric) RETURNING id
                """, "C-US83-" + nextReceipt++, methodId, financialAccountId, Date.valueOf(paidOn), amount);
        for (long charge : charges) {
            jdbc.update("UPDATE charges SET status = 'PAID', payment_id = ? WHERE id = ?", payment, charge);
        }
        return payment;
    }

    private void transfer(int from, int to, String date, String amount) {
        jdbc.update("""
                INSERT INTO account_transfers (from_financial_account_id, to_financial_account_id, transfer_date, amount)
                VALUES (?, ?, ?, ?::numeric)
                """, from, to, Date.valueOf(date), amount);
    }

    private long visit(int collectorId, int memberId, int month, String result, String visitedOn, String notes,
                       Integer paymentId) {
        return jdbc.queryForObject("""
                INSERT INTO collection_assignments (collector_id, member_id, billing_period_id, result, visit_notes,
                                                    visited_on, payment_id)
                VALUES (?, ?, ?, ?::visit_result, ?, ?, ?) RETURNING id
                """, Long.class, collectorId, memberId, period(month), result, notes,
                visitedOn == null ? null : Date.valueOf(visitedOn), paymentId);
    }

    private MockHttpSession login(String role) throws Exception {
        String email = "us83." + role.toLowerCase() + "@test.com";
        int userId = insert("INSERT INTO users (person_id, email, password_hash) VALUES (?, ?, ?) RETURNING id",
                person("Usuario", role, null), email, passwordEncoder.encode(PASSWORD));
        jdbc.update("INSERT INTO user_roles (user_id, role) VALUES (?, ?::user_role)", userId, role);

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
}
