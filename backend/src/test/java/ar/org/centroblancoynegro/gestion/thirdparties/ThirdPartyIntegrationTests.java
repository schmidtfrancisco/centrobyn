package ar.org.centroblancoynegro.gestion.thirdparties;

import jakarta.persistence.EntityManager;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * US-64: administrar los terceros. Corre contra la base de tests; cada test se
 * deshace al terminar. Los terceros de prueba llevan razones sociales que
 * empiezan con "Zq" para poder buscarlos sin chocar con otros datos.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ThirdPartyIntegrationTests {

    private static final String PASSWORD = "Prueba2026";
    private static final String URL = "/api/third-parties";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    JsonMapper jsonMapper;

    /** El pedido corre dentro de la transacción del test: hay que bajar los cambios antes de leer con SQL. */
    @Autowired
    EntityManager entityManager;

    private record Login(MockHttpSession session, Cookie xsrf) {
    }

    private Login staff;

    @BeforeEach
    void setUp() throws Exception {
        staff = login("secretaria@test.com", "STAFF");
    }

    // ---- Ver -------------------------------------------------------------

    @Test
    void list_showsActiveAndInactiveThirdParties_withTheirLinkedPerson() throws Exception {
        int personId = insertPerson("Juan Carlos", "Medina", "23456789", "jc@correo.com", "351 488-9021", "Bv. 1");
        int linked = insertThirdParty("Zq Medina Instalaciones", "20234567891", personId, true);
        int inactive = insertThirdParty("Zq Imprenta Sur", null, null, false);

        mvc.perform(get(URL).param("search", "zq").session(staff.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(25))
                .andExpect(jsonPath("$.items[0].id").value(inactive))
                .andExpect(jsonPath("$.items[0].legalName").value("Zq Imprenta Sur"))
                .andExpect(jsonPath("$.items[0].taxId").value((Object) null))
                .andExpect(jsonPath("$.items[0].person").value((Object) null))
                .andExpect(jsonPath("$.items[0].isActive").value(false))
                .andExpect(jsonPath("$.items[1].id").value(linked))
                .andExpect(jsonPath("$.items[1].taxId").value("20234567891"))
                .andExpect(jsonPath("$.items[1].person.id").value(personId))
                .andExpect(jsonPath("$.items[1].person.firstName").value("Juan Carlos"))
                .andExpect(jsonPath("$.items[1].person.lastName").value("Medina"))
                .andExpect(jsonPath("$.items[1].isActive").value(true));
    }

    @Test
    void list_withoutSearch_countsEveryThirdParty() throws Exception {
        insertThirdParty("Zq Uno", null, null, true);
        insertThirdParty("Zq Dos", null, null, false);
        long all = jdbc.queryForObject("SELECT count(*) FROM third_parties", Long.class);

        mvc.perform(get(URL).session(staff.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(all));
    }

    @Test
    void search_matchesLegalName_ignoringCaseAndAccents() throws Exception {
        int id = insertThirdParty("Zq Ferretería Ríos", null, null, true);
        insertThirdParty("Zq Kiosco", null, null, true);

        mvc.perform(get(URL).param("search", "FERRETERIA rios").session(staff.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(id));
    }

    @Test
    void search_matchesTaxId_withOrWithoutDashes() throws Exception {
        int id = insertThirdParty("Zq Ferretería", "30714523986", null, true);
        insertThirdParty("Zq Otro", "30111111118", null, true);

        for (String text : List.of("30-71452398-6", "30714523986", "71452398", "-7145-")) {
            mvc.perform(get(URL).param("search", text).session(staff.session()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.total").value(1))
                    .andExpect(jsonPath("$.items[0].id").value(id));
        }
    }

    @Test
    void search_treatsLikeWildcardsAsText() throws Exception {
        insertThirdParty("Zq Ferretería", null, null, true);

        mvc.perform(get(URL).param("search", "zq%").session(staff.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void pages_are25ByDefault_orderedByLegalName_withoutRepeatingOrSkipping() throws Exception {
        List<String> names = new ArrayList<>();
        for (int i = 1; i <= 30; i++) {
            String name = "Zq Proveedor %02d".formatted(31 - i);
            names.add(name);
            insertThirdParty(name, null, null, i % 2 == 0);
        }
        // Con tilde ordena junto a la letra sin tilde, no al final.
        insertThirdParty("Zq Óptica", null, null, true);
        insertThirdParty("Zq Ña", null, null, true);

        JsonNode first = json(mvc.perform(get(URL).param("search", "zq").session(staff.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(32))
                .andExpect(jsonPath("$.items", hasSize(25)))
                .andReturn());
        JsonNode second = json(mvc.perform(get(URL).param("search", "zq").param("page", "1")
                        .session(staff.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.total").value(32))
                .andExpect(jsonPath("$.items", hasSize(7)))
                .andReturn());

        List<String> seen = new ArrayList<>();
        first.get("items").forEach(item -> seen.add(item.get("legalName").asString()));
        second.get("items").forEach(item -> seen.add(item.get("legalName").asString()));
        assertThat(seen).hasSize(32).doesNotHaveDuplicates();
        assertThat(seen.get(0)).isEqualTo("Zq Ña");
        assertThat(seen.get(1)).isEqualTo("Zq Óptica");
        assertThat(seen.subList(2, 32)).isSorted();
    }

    @Test
    void pageSize_canBe50Or100() throws Exception {
        for (int i = 0; i < 60; i++) {
            insertThirdParty("Zq Tercero %02d".formatted(i), null, null, true);
        }

        mvc.perform(get(URL).param("search", "zq").param("size", "50").session(staff.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(50))
                .andExpect(jsonPath("$.items", hasSize(50)));
        mvc.perform(get(URL).param("search", "zq").param("size", "100").session(staff.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(60)))
                .andExpect(jsonPath("$.total").value(60));
    }

    @Test
    void pageSize_otherThan25_50_100_isRejected() throws Exception {
        expectValidationError(mvc.perform(get(URL).param("size", "10").session(staff.session())), "size");
        expectValidationError(mvc.perform(get(URL).param("page", "-1").session(staff.session())), "page");
        expectValidationError(mvc.perform(get(URL).param("page", "x").session(staff.session())), "page");
    }

    @Test
    void detail_ofAThirdPartyWithOwnContact() throws Exception {
        int id = jdbc.queryForObject("""
                INSERT INTO third_parties (legal_name, tax_id, email, phone, address, notes, is_active)
                VALUES ('Zq Ferretería', '30714523986', 'a@b.com', '351 472-3310', 'Av. Colón 2240', 'Martes', true)
                RETURNING id
                """, Integer.class);

        mvc.perform(get(URL + "/" + id).session(staff.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.legalName").value("Zq Ferretería"))
                .andExpect(jsonPath("$.taxId").value("30714523986"))
                .andExpect(jsonPath("$.email").value("a@b.com"))
                .andExpect(jsonPath("$.phone").value("351 472-3310"))
                .andExpect(jsonPath("$.address").value("Av. Colón 2240"))
                .andExpect(jsonPath("$.notes").value("Martes"))
                .andExpect(jsonPath("$.isActive").value(true))
                .andExpect(jsonPath("$.person").value((Object) null));
    }

    @Test
    void detail_ofALinkedThirdParty_showsThePersonContact() throws Exception {
        int personId = insertPerson("Juan Carlos", "Medina", "23456789", "jc@correo.com", "351 488-9021", "Bv. 1");
        int id = insertThirdParty("Zq Medina", null, personId, true);

        mvc.perform(get(URL + "/" + id).session(staff.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value((Object) null))
                .andExpect(jsonPath("$.person.id").value(personId))
                .andExpect(jsonPath("$.person.firstName").value("Juan Carlos"))
                .andExpect(jsonPath("$.person.lastName").value("Medina"))
                .andExpect(jsonPath("$.person.documentType").value("DNI"))
                .andExpect(jsonPath("$.person.documentNumber").value("23456789"))
                .andExpect(jsonPath("$.person.email").value("jc@correo.com"))
                .andExpect(jsonPath("$.person.phone").value("351 488-9021"))
                .andExpect(jsonPath("$.person.address").value("Bv. 1"));
    }

    @Test
    void detail_ofAnUnknownThirdParty_is404() throws Exception {
        mvc.perform(get(URL + "/0").session(staff.session()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("THIRD_PARTY_NOT_FOUND"));
    }

    // ---- Alta ------------------------------------------------------------

    @Test
    void create_withLegalNameOnly_isActive() throws Exception {
        MvcResult result = create(body("  Zq Kiosco  ", null, null, null, null, null, null))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.legalName").value("Zq Kiosco"))
                .andExpect(jsonPath("$.taxId").value((Object) null))
                .andExpect(jsonPath("$.isActive").value(true))
                .andExpect(jsonPath("$.person").value((Object) null))
                .andReturn();
        int id = idOf(result);
        assertThat(result.getResponse().getHeader("Location")).isEqualTo(URL + "/" + id);

        entityManager.flush();
        assertThat(jdbc.queryForObject("SELECT is_active FROM third_parties WHERE id = ?", Boolean.class, id))
                .isTrue();
    }

    @Test
    void create_withEveryField_savesThem() throws Exception {
        create(body("Zq Ferretería", "30-71452398-6", null, " a@b.com ", "351 472-3310", "Av. Colón",
                "Entregan los martes"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.taxId").value("30714523986"))
                .andExpect(jsonPath("$.email").value("a@b.com"))
                .andExpect(jsonPath("$.phone").value("351 472-3310"))
                .andExpect(jsonPath("$.address").value("Av. Colón"))
                .andExpect(jsonPath("$.notes").value("Entregan los martes"));
    }

    @Test
    void create_withoutTaxId_twoThirdPartiesDoNotCollide() throws Exception {
        create(body("Zq Uno", null, null, null, null, null, null)).andExpect(status().isCreated());
        create(body("Zq Dos", "   ", null, null, null, null, null))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.taxId").value((Object) null));
    }

    @Test
    void taxId_isSavedWithDigitsOnly() throws Exception {
        create(body("Zq Uno", "30714523986", null, null, null, null, null))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.taxId").value("30714523986"));
        create(body("Zq Dos", "20-23456789-1", null, null, null, null, null))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.taxId").value("20234567891"));
    }

    @Test
    void taxId_withoutExactly11Digits_isRejected() throws Exception {
        for (String taxId : List.of("30-7145239-6", "3071452398A", "307145239861", "30 71452398 6")) {
            expectValidationError(create(body("Zq Uno", taxId, null, null, null, null, null)), "taxId");
        }
        int id = insertThirdParty("Zq Uno", null, null, true);
        expectValidationError(update(id, body("Zq Uno", "123", null, null, null, null, null)), "taxId");
    }

    @Test
    void legalName_isRequired() throws Exception {
        expectValidationError(create(body(null, null, null, null, null, null, null)), "legalName");
        expectValidationError(create(body("   ", null, null, null, null, null, null)), "legalName");
        expectValidationError(create(body("x".repeat(121), null, null, null, null, null, null)), "legalName");
        expectValidationError(create(body(null, "1", null, null, null, null, null)), "legalName", "taxId");
    }

    @Test
    void ownContact_tooLong_isRejected() throws Exception {
        expectValidationError(create(body("Zq", null, null, "e".repeat(121), "p".repeat(31), "a".repeat(151), null)),
                "email", "phone", "address");
    }

    @Test
    void duplicateTaxId_isRejected_evenAgainstAnInactiveOne_withOrWithoutDashes() throws Exception {
        int other = insertThirdParty("Zq Ferretería Ríos", "30714523986", null, false);

        for (String taxId : List.of("30714523986", "30-71452398-6")) {
            expectConflict(create(body("Zq Ferretería Ríos Hnos.", taxId, null, null, null, null, null)),
                    "DUPLICATE_TAX_ID", other, "Zq Ferretería Ríos");
        }
    }

    // ---- Vínculo con una persona -----------------------------------------

    @Test
    void link_toAPerson_ignoresTheOwnContact() throws Exception {
        int personId = insertPerson("Juan Carlos", "Medina", "23456789", "jc@correo.com", "351 488-9021", null);

        MvcResult result = create(body("Zq Medina", null, personId, "propio@b.com", "351 000", "Calle", null))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value((Object) null))
                .andExpect(jsonPath("$.phone").value((Object) null))
                .andExpect(jsonPath("$.address").value((Object) null))
                .andExpect(jsonPath("$.person.id").value(personId))
                .andExpect(jsonPath("$.person.email").value("jc@correo.com"))
                .andReturn();

        entityManager.flush();
        Map<String, Object> row = jdbc.queryForMap(
                "SELECT person_id, email, phone, address FROM third_parties WHERE id = ?", idOf(result));
        assertThat(row.get("person_id")).isEqualTo(personId);
        assertThat(row.get("email")).isNull();
        assertThat(row.get("phone")).isNull();
        assertThat(row.get("address")).isNull();
    }

    @Test
    void link_toAnUnknownPerson_isRejected() throws Exception {
        expectValidationError(create(body("Zq", null, 0, null, null, null, null)), "personId");
    }

    @Test
    void link_toAPersonAlreadyLinked_isRejected() throws Exception {
        int personId = insertPerson("Héctor", "Ríos", null, null, null, null);
        int other = insertThirdParty("Zq Transportes Ríos", null, personId, false);

        expectConflict(create(body("Zq Corralón", null, personId, null, null, null, null)),
                "PERSON_ALREADY_LINKED", other, "Zq Transportes Ríos");

        int id = insertThirdParty("Zq Corralón", null, null, true);
        expectConflict(update(id, body("Zq Corralón", null, personId, null, null, null, null)),
                "PERSON_ALREADY_LINKED", other, "Zq Transportes Ríos");
    }

    @Test
    void linkingAThirdPartyWithOwnContact_deletesTheOwnContact() throws Exception {
        int personId = insertPerson("Julieta", "Ríos", null, "julieta@correo.com", null, null);
        int id = jdbc.queryForObject("""
                INSERT INTO third_parties (legal_name, email, phone, address)
                VALUES ('Zq Ferretería', 'a@b.com', '351 472', 'Av. Colón') RETURNING id
                """, Integer.class);

        update(id, body("Zq Ferretería", null, personId, "a@b.com", "351 472", "Av. Colón", null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value((Object) null))
                .andExpect(jsonPath("$.person.email").value("julieta@correo.com"));

        entityManager.flush();
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM third_parties WHERE id = ? AND email IS NULL AND phone IS NULL"
                        + " AND address IS NULL AND person_id = ?", Integer.class, id, personId)).isEqualTo(1);
    }

    @Test
    void unlink_leavesTheThirdPartyWithoutPersonAndWithoutContact() throws Exception {
        int personId = insertPerson("Juan Carlos", "Medina", null, "jc@correo.com", "351", "Bv. 1");
        int id = insertThirdParty("Zq Medina", null, personId, true);

        update(id, body("Zq Medina", null, null, null, null, null, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.person").value((Object) null))
                .andExpect(jsonPath("$.email").value((Object) null))
                .andExpect(jsonPath("$.phone").value((Object) null))
                .andExpect(jsonPath("$.address").value((Object) null));

        entityManager.flush();
        assertThat(jdbc.queryForObject("SELECT person_id FROM third_parties WHERE id = ?", Integer.class, id))
                .isNull();
    }

    @Test
    void unlink_andLoadOwnContact() throws Exception {
        int personId = insertPerson("Juan Carlos", "Medina", null, "jc@correo.com", null, null);
        int id = insertThirdParty("Zq Medina", null, personId, true);

        update(id, body("Zq Medina", null, null, "propio@b.com", "351 111", "Calle 1", null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.person").value((Object) null))
                .andExpect(jsonPath("$.email").value("propio@b.com"))
                .andExpect(jsonPath("$.phone").value("351 111"))
                .andExpect(jsonPath("$.address").value("Calle 1"));
    }

    // ---- Editar ----------------------------------------------------------

    @Test
    void update_changesTheData() throws Exception {
        int id = insertThirdParty("Zq Ferretería", "30714523986", null, true);

        update(id, body("Zq Ferretería Ríos", "20-23456789-1", null, "a@b.com", "351", "Calle", "Notas"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.legalName").value("Zq Ferretería Ríos"))
                .andExpect(jsonPath("$.taxId").value("20234567891"))
                .andExpect(jsonPath("$.email").value("a@b.com"))
                .andExpect(jsonPath("$.notes").value("Notas"))
                .andExpect(jsonPath("$.isActive").value(true));

        update(id, body("Zq Ferretería Ríos", null, null, null, null, null, ""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.taxId").value((Object) null))
                .andExpect(jsonPath("$.notes").value((Object) null));
    }

    @Test
    void update_toATaxIdOfAnother_isRejected_withOrWithoutDashes() throws Exception {
        int other = insertThirdParty("Zq Otro", "30714523986", null, true);
        int id = insertThirdParty("Zq Mío", "20234567891", null, true);

        for (String taxId : List.of("30714523986", "30-71452398-6")) {
            expectConflict(update(id, body("Zq Mío", taxId, null, null, null, null, null)),
                    "DUPLICATE_TAX_ID", other, "Zq Otro");
        }
    }

    @Test
    void update_keepingItsOwnTaxIdAndPerson_isNotADuplicate() throws Exception {
        int personId = insertPerson("Juan", "Medina", null, null, null, null);
        int id = insertThirdParty("Zq Mío", "20234567891", personId, true);

        update(id, body("Zq Mío renombrado", "20-23456789-1", personId, null, null, null, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.legalName").value("Zq Mío renombrado"));
    }

    @Test
    void update_ofAnUnknownThirdParty_is404() throws Exception {
        update(0, body("Zq", null, null, null, null, null, null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("THIRD_PARTY_NOT_FOUND"));
    }

    // ---- Desactivar y reactivar ------------------------------------------

    @Test
    void deactivate_andReactivate() throws Exception {
        int id = insertThirdParty("Zq Ferretería", null, null, true);

        mvc.perform(mutation(post(URL + "/" + id + "/deactivate"), staff))
                .andExpect(status().isNoContent());
        assertThat(isActive(id)).isFalse();

        // Desactivar uno inactivo no hace nada.
        mvc.perform(mutation(post(URL + "/" + id + "/deactivate"), staff))
                .andExpect(status().isNoContent());
        assertThat(isActive(id)).isFalse();

        mvc.perform(mutation(post(URL + "/" + id + "/reactivate"), staff))
                .andExpect(status().isNoContent());
        assertThat(isActive(id)).isTrue();
    }

    @Test
    void deactivate_ofAnUnknownThirdParty_is404() throws Exception {
        mvc.perform(mutation(post(URL + "/0/deactivate"), staff))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("THIRD_PARTY_NOT_FOUND"));
    }

    // ---- Lo que no toca --------------------------------------------------

    @Test
    void editingDeactivatingOrUnlinking_doesNotTouchThePersonOrItsRoles() throws Exception {
        int personId = insertPerson("Juan Carlos", "Medina", "23456789", "jc@correo.com", "351 488", "Bv. 1");
        int userId = jdbc.queryForObject(
                "INSERT INTO users (person_id, email) VALUES (?, 'medina@test.com') RETURNING id",
                Integer.class, personId);
        jdbc.update("INSERT INTO user_roles (user_id, role) VALUES (?, 'STAFF'::user_role)", userId);
        Map<String, Object> before = personRow(personId);
        int id = insertThirdParty("Zq Medina", null, personId, true);

        update(id, body("Zq Medina SRL", null, personId, "otro@b.com", "999", "Otra", "Notas"))
                .andExpect(status().isOk());
        mvc.perform(mutation(post(URL + "/" + id + "/deactivate"), staff)).andExpect(status().isNoContent());
        update(id, body("Zq Medina SRL", null, null, null, null, null, null)).andExpect(status().isOk());

        entityManager.flush();
        assertThat(personRow(personId)).isEqualTo(before);
        assertThat(jdbc.queryForList("SELECT role::text FROM user_roles WHERE user_id = ?", String.class, userId))
                .containsExactly("STAFF");
    }

    @Test
    void deactivating_keepsItsMovementsActiveAndInItsName() throws Exception {
        int id = insertThirdParty("Zq Ferretería", null, null, true);
        long movementId = insertExpense(id);

        mvc.perform(mutation(post(URL + "/" + id + "/deactivate"), staff)).andExpect(status().isNoContent());

        entityManager.flush();
        Map<String, Object> row = jdbc.queryForMap(
                "SELECT third_party_id, status::text AS status FROM cash_transactions WHERE id = ?", movementId);
        assertThat(row.get("third_party_id")).isEqualTo(id);
        assertThat(row.get("status")).isEqualTo("ACTIVE");
    }

    @Test
    void thereIsNoDelete() throws Exception {
        int id = insertThirdParty("Zq Ferretería", null, null, true);

        int status = mvc.perform(mutation(delete(URL + "/" + id), staff)).andReturn().getResponse().getStatus();
        assertThat(status).isIn(404, 405);
        entityManager.flush();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM third_parties WHERE id = ?", Integer.class, id))
                .isEqualTo(1);
    }

    // ---- Permisos --------------------------------------------------------

    @Test
    void withoutSession_everyEndpointIsUnauthenticated() throws Exception {
        int id = insertThirdParty("Zq", null, null, true);
        Cookie xsrf = mvc.perform(get("/api/auth/me")).andReturn().getResponse().getCookie("XSRF-TOKEN");

        expectUnauthenticated(mvc.perform(get(URL)));
        expectUnauthenticated(mvc.perform(get(URL + "/" + id)));
        expectUnauthenticated(mvc.perform(withXsrf(post(URL), xsrf).content(body("Zq", null, null, null, null,
                null, null))));
        expectUnauthenticated(mvc.perform(withXsrf(put(URL + "/" + id), xsrf).content(body("Zq", null, null, null,
                null, null, null))));
        expectUnauthenticated(mvc.perform(withXsrf(post(URL + "/" + id + "/deactivate"), xsrf)));
        expectUnauthenticated(mvc.perform(withXsrf(post(URL + "/" + id + "/reactivate"), xsrf)));
    }

    @Test
    void adminManages_accountantOnlySees_gatekeeperNothing() throws Exception {
        int id = insertThirdParty("Zq", null, null, true);
        Login admin = login("admin@test.com", "ADMIN");
        Login accountant = login("contador@test.com", "ACCOUNTANT");
        Login gatekeeper = login("portero@test.com", "GATEKEEPER");

        mvc.perform(mutation(post(URL), admin).content(body("Zq Admin", null, null, null, null, null, null)))
                .andExpect(status().isCreated());

        mvc.perform(get(URL).session(accountant.session())).andExpect(status().isOk());
        mvc.perform(get(URL + "/" + id).session(accountant.session())).andExpect(status().isOk());
        expectForbidden(mvc.perform(mutation(post(URL), accountant)
                .content(body("Zq", null, null, null, null, null, null))));
        expectForbidden(mvc.perform(mutation(post(URL + "/" + id + "/deactivate"), accountant)));

        expectForbidden(mvc.perform(get(URL).session(gatekeeper.session())));
    }

    // ---- Ayudas ----------------------------------------------------------

    private Login login(String email, String role) throws Exception {
        Integer personId = jdbc.queryForObject(
                "INSERT INTO people (first_name, last_name) VALUES ('Usuario', ?) RETURNING id", Integer.class, role);
        Integer userId = jdbc.queryForObject(
                "INSERT INTO users (person_id, email, password_hash) VALUES (?, ?, ?) RETURNING id",
                Integer.class, personId, email, passwordEncoder.encode(PASSWORD));
        jdbc.update("INSERT INTO user_roles (user_id, role) VALUES (?, ?::user_role)", userId, role);

        Cookie anonymousXsrf = mvc.perform(get("/api/auth/me")).andReturn().getResponse().getCookie("XSRF-TOKEN");
        MvcResult result = mvc.perform(post("/api/auth/login")
                        .cookie(anonymousXsrf)
                        .header("X-XSRF-TOKEN", anonymousXsrf.getValue())
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("email", email)
                        .param("password", PASSWORD))
                .andExpect(status().isNoContent())
                .andReturn();
        // Al entrar, Spring borra el token anterior (cookie vacía) y manda uno nuevo: se usa el último.
        Cookie xsrf = Arrays.stream(result.getResponse().getCookies())
                .filter(c -> c.getName().equals("XSRF-TOKEN") && !c.getValue().isEmpty())
                .reduce((first, second) -> second)
                .orElseThrow();
        return new Login((MockHttpSession) result.getRequest().getSession(false), xsrf);
    }

    private MockHttpServletRequestBuilder withXsrf(MockHttpServletRequestBuilder request, Cookie xsrf) {
        return request.cookie(xsrf).header("X-XSRF-TOKEN", xsrf.getValue()).contentType(MediaType.APPLICATION_JSON);
    }

    private MockHttpServletRequestBuilder mutation(MockHttpServletRequestBuilder request, Login login) {
        return withXsrf(request, login.xsrf()).session(login.session());
    }

    private ResultActions create(String json) throws Exception {
        return mvc.perform(mutation(post(URL), staff).content(json));
    }

    private ResultActions update(int id, String json) throws Exception {
        return mvc.perform(mutation(put(URL + "/" + id), staff).content(json));
    }

    private String body(String legalName, String taxId, Integer personId, String email, String phone,
                        String address, String notes) throws Exception {
        Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("legalName", legalName);
        body.put("taxId", taxId);
        body.put("personId", personId);
        body.put("email", email);
        body.put("phone", phone);
        body.put("address", address);
        body.put("notes", notes);
        return jsonMapper.writeValueAsString(body);
    }

    private JsonNode json(MvcResult result) throws Exception {
        return jsonMapper.readTree(result.getResponse().getContentAsString());
    }

    private int idOf(MvcResult result) throws Exception {
        return json(result).get("id").asInt();
    }

    private void expectUnauthenticated(ResultActions result) throws Exception {
        result.andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    private void expectForbidden(ResultActions result) throws Exception {
        result.andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    private void expectValidationError(ResultActions result, String... fields) throws Exception {
        result.andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.details.fields", containsInAnyOrder((Object[]) fields)));
    }

    private void expectConflict(ResultActions result, String code, int id, String legalName) throws Exception {
        result.andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.details.thirdParty.id").value(id))
                .andExpect(jsonPath("$.details.thirdParty.legalName").value(legalName));
    }

    private int insertPerson(String firstName, String lastName, String document, String email, String phone,
                             String address) {
        return jdbc.queryForObject("""
                INSERT INTO people (first_name, last_name, document_number, email, phone, address)
                VALUES (?, ?, ?, ?, ?, ?) RETURNING id
                """, Integer.class, firstName, lastName, document, email, phone, address);
    }

    private int insertThirdParty(String legalName, String taxId, Integer personId, boolean active) {
        return jdbc.queryForObject("""
                INSERT INTO third_parties (legal_name, tax_id, person_id, is_active)
                VALUES (?, ?, ?, ?) RETURNING id
                """, Integer.class, legalName, taxId, personId, active);
    }

    private long insertExpense(int thirdPartyId) {
        int accountId = jdbc.queryForObject("""
                INSERT INTO accounts (number_code, name, account_type, is_postable, is_active)
                VALUES ('9.9', 'Gasto de prueba', 'EXPENSE'::account_type, true, true) RETURNING id
                """, Integer.class);
        int assetId = jdbc.queryForObject("""
                INSERT INTO accounts (number_code, name, account_type, is_postable, is_active)
                VALUES ('9.8', 'Caja de prueba', 'ASSET'::account_type, true, true) RETURNING id
                """, Integer.class);
        int financialAccountId = jdbc.queryForObject("""
                INSERT INTO financial_accounts (name, account_type, account_id)
                VALUES ('Caja de prueba', 'CASH'::financial_account_type, ?) RETURNING id
                """, Integer.class, assetId);
        int paymentMethodId = jdbc.queryForObject(
                "INSERT INTO payment_methods (name) VALUES ('Medio de prueba') RETURNING id", Integer.class);
        return jdbc.queryForObject("""
                INSERT INTO cash_transactions (direction, result_account_id, financial_account_id, payment_method_id,
                                               transaction_date, description, total_amount, third_party_id)
                VALUES ('EXPENSE'::transaction_direction, ?, ?, ?, DATE '2026-03-10', 'Tornillos', ?, ?)
                RETURNING id
                """, Long.class, accountId, financialAccountId, paymentMethodId, new BigDecimal("1500.00"),
                thirdPartyId);
    }

    private boolean isActive(int id) {
        entityManager.flush();
        entityManager.clear();
        return jdbc.queryForObject("SELECT is_active FROM third_parties WHERE id = ?", Boolean.class, id);
    }

    private Map<String, Object> personRow(int personId) {
        return jdbc.queryForMap("""
                SELECT first_name, last_name, document_type::text AS document_type, document_number,
                       email, phone, address
                FROM people WHERE id = ?
                """, personId);
    }
}
