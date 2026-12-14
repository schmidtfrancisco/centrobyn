package ar.org.centroblancoynegro.gestion.members;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * US-2: buscar y listar socios con filtros. Corre contra la base de tests;
 * cada test se deshace al terminar. Para no depender de otros socios que haya
 * en la base, casi todos filtran por una categoría propia del test.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class MemberListIntegrationTests {

    private static final String PASSWORD = "Prueba2026";
    private static final String URL = "/api/members";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder passwordEncoder;

    private int categoryId;
    private int nextNumber = 900001;
    private MockHttpSession session;

    @BeforeEach
    void setUp() throws Exception {
        categoryId = insertCategory("Categoría listado", true);
        session = login("STAFF");
    }

    // ---- Datos de los socios ----------------------------------------------------

    @Test
    void list_returnsTheMemberData() throws Exception {
        int retired = insertCategory("Categoría vieja listado", false);
        int personId = insertPerson("María Elena", "Zzgauna", "17482309");
        int id = insertMember(personId, 901042, retired, null);

        find(param("categoryId", retired))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"items": [{"id": %d, "memberNumber": 901042, "firstName": "María Elena",
                                    "lastName": "Zzgauna", "documentType": "DNI", "documentNumber": "17482309",
                                    "category": {"id": %d, "name": "Categoría vieja listado", "isActive": false},
                                    "status": "ACTIVE"}],
                         "page": 0, "size": 25, "total": 1}
                        """.formatted(id, retired), JsonCompareMode.STRICT));
    }

    @Test
    void list_withoutDocument_isNull() throws Exception {
        int personId = jdbc.queryForObject(
                "INSERT INTO people (first_name, last_name, document_type) VALUES ('Ana', 'Zzsosa', NULL) RETURNING id",
                Integer.class);
        insertMember(personId, nextNumber++, categoryId, null);

        find(inCategory())
                .andExpect(jsonPath("$.items[0].documentType").isEmpty())
                .andExpect(jsonPath("$.items[0].documentNumber").isEmpty());
    }

    // ---- Orden --------------------------------------------------------------------

    @Test
    void list_byDefault_isOrderedByLastNameThenFirstName_ignoringAccents() throws Exception {
        insertMember("Juan", "Zzperez", "90000001");
        insertMember("Ana", "Zzpérez", "90000002");
        insertMember("Ana", "Zzalvarez", "90000003");
        insertMember("Ñoño", "Zzórtiz", "90000004");

        find(inCategory())
                .andExpect(jsonPath("$.items[*].lastName", contains("Zzalvarez", "Zzórtiz", "Zzpérez", "Zzperez")))
                .andExpect(jsonPath("$.items[*].firstName", contains("Ana", "Ñoño", "Ana", "Juan")));
    }

    @Test
    void list_byNameDescending() throws Exception {
        insertMember("Juan", "Zzperez", "90000001");
        insertMember("Ana", "Zzalvarez", "90000003");

        find(inCategory().param("sort", "name").param("direction", "desc"))
                .andExpect(jsonPath("$.items[*].lastName", contains("Zzperez", "Zzalvarez")));
    }

    @Test
    void list_byMemberNumber_ascendingAndDescending() throws Exception {
        insertMember(insertPerson("A", "Zzuno", null), 900300, categoryId, null);
        insertMember(insertPerson("B", "Zzdos", null), 900100, categoryId, null);
        insertMember(insertPerson("C", "Zztres", null), 900200, categoryId, null);

        find(inCategory().param("sort", "memberNumber"))
                .andExpect(jsonPath("$.items[*].memberNumber", contains(900100, 900200, 900300)));
        find(inCategory().param("sort", "memberNumber").param("direction", "desc"))
                .andExpect(jsonPath("$.items[*].memberNumber", contains(900300, 900200, 900100)));
    }

    /** "8123456" va antes que "12345678", y los que no tienen documento quedan al final. */
    @Test
    void list_byDocument_isNumeric_withMissingLast() throws Exception {
        insertMember("A", "Zzuno", "12345678");
        insertMember("B", "Zzdos", "8123456");
        insertMember("C", "Zztres", null);

        find(inCategory().param("sort", "documentNumber"))
                .andExpect(jsonPath("$.items[*].lastName", contains("Zzdos", "Zzuno", "Zztres")));
        find(inCategory().param("sort", "documentNumber").param("direction", "desc"))
                .andExpect(jsonPath("$.items[*].lastName", contains("Zzuno", "Zzdos", "Zztres")));
    }

    @Test
    void list_byCategory_thenByName() throws Exception {
        int other = insertCategory("Aaa listado", true);
        insertMember(insertPerson("A", "Zzb", null), nextNumber++, categoryId, null);
        insertMember(insertPerson("B", "Zza", null), nextNumber++, categoryId, null);
        insertMember(insertPerson("C", "Zzc", null), nextNumber++, other, null);

        find(get(URL).param("search", "zz").param("sort", "category"))
                .andExpect(jsonPath("$.items[*].lastName", contains("Zzc", "Zza", "Zzb")));
        find(get(URL).param("search", "zz").param("sort", "category").param("direction", "desc"))
                .andExpect(jsonPath("$.items[*].lastName", contains("Zza", "Zzb", "Zzc")));
    }

    @Test
    void list_byStatus() throws Exception {
        insertMember(insertPerson("A", "Zza", null), nextNumber++, categoryId, LocalDate.of(2026, 1, 10));
        insertMember(insertPerson("B", "Zzb", null), nextNumber++, categoryId, null);

        find(inCategory().param("status", "ALL").param("sort", "status"))
                .andExpect(jsonPath("$.items[*].status", contains("ACTIVE", "INACTIVE")));
        find(inCategory().param("status", "ALL").param("sort", "status").param("direction", "desc"))
                .andExpect(jsonPath("$.items[*].status", contains("INACTIVE", "ACTIVE")));
    }

    // ---- Búsqueda -----------------------------------------------------------------

    @ParameterizedTest
    @ValueSource(strings = {"perez", "PÉREZ", "zzpér", "juan", "Zzperez juan", "juan zzpérez", "Zzpérez, Juan"})
    void search_byPartOfTheName_ignoringCaseAndAccents(String text) throws Exception {
        insertMember("Juan Carlos", "Zzpérez", "90000001");
        insertMember("Ana", "Zzgómez", "90000002");

        find(inCategory().param("search", text))
                .andExpect(jsonPath("$.items[*].lastName", contains("Zzpérez")))
                .andExpect(jsonPath("$.total").value(1));
    }

    @Test
    void search_eachWordMustMatch() throws Exception {
        insertMember("Juan", "Zzpérez", "90000001");
        insertMember("Ana", "Zzpérez", "90000002");

        find(inCategory().param("search", "zzperez ana"))
                .andExpect(jsonPath("$.items[*].firstName", contains("Ana")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"31204660", "31.204.660", " 31.204.660 "})
    void search_byFullDocument_withOrWithoutDots(String text) throws Exception {
        insertMember("Juan", "Zzpérez", "31204660");
        insertMember("Ana", "Zzgómez", "31204661");

        find(inCategory().param("search", text))
                .andExpect(jsonPath("$.items[*].lastName", contains("Zzpérez")));
    }

    @Test
    void search_byPartOfTheDocument_findsNothing() throws Exception {
        insertMember("Juan", "Zzpérez", "31204660");

        find(inCategory().param("search", "312046"))
                .andExpect(jsonPath("$.items", hasSize(0)))
                .andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void search_byMemberNumber_alsoFindsTheDocumentWithThatNumber() throws Exception {
        insertMember(insertPerson("Juan", "Zzsocio", "31204660"), 901042, categoryId, null);
        insertMember(insertPerson("Ana", "Zzdocumento", "901042"), 901043, categoryId, null);
        insertMember(insertPerson("Otro", "Zzotro", "901044"), 901044, categoryId, null);

        find(inCategory().param("search", "901042"))
                .andExpect(jsonPath("$.items[*].lastName", containsInAnyOrder("Zzsocio", "Zzdocumento")))
                .andExpect(jsonPath("$.total").value(2));
    }

    // ---- Filtros ------------------------------------------------------------------

    @Test
    void list_byDefault_onlyActive() throws Exception {
        insertMember(insertPerson("A", "Zzactivo", null), nextNumber++, categoryId, null);
        insertMember(insertPerson("B", "Zzinactivo", null), nextNumber++, categoryId, LocalDate.of(2026, 1, 10));

        find(inCategory())
                .andExpect(jsonPath("$.items[*].lastName", contains("Zzactivo")));
        find(inCategory().param("status", "ACTIVE"))
                .andExpect(jsonPath("$.items[*].lastName", contains("Zzactivo")));
    }

    @Test
    void list_byStatusFilter() throws Exception {
        insertMember(insertPerson("A", "Zzactivo", null), nextNumber++, categoryId, null);
        insertMember(insertPerson("B", "Zzinactivo", null), nextNumber++, categoryId, LocalDate.of(2026, 1, 10));

        find(inCategory().param("status", "INACTIVE"))
                .andExpect(jsonPath("$.items[*].lastName", contains("Zzinactivo")));
        find(inCategory().param("status", "ALL"))
                .andExpect(jsonPath("$.items[*].lastName", contains("Zzactivo", "Zzinactivo")))
                .andExpect(jsonPath("$.total").value(2));
    }

    @Test
    void list_byCategoryAndStatus_together() throws Exception {
        int other = insertCategory("Otra listado", true);
        insertMember(insertPerson("A", "Zzsi", null), nextNumber++, categoryId, LocalDate.of(2026, 1, 10));
        insertMember(insertPerson("B", "Zzactivo", null), nextNumber++, categoryId, null);
        insertMember(insertPerson("C", "Zzotra", null), nextNumber++, other, LocalDate.of(2026, 1, 10));

        find(inCategory().param("status", "INACTIVE"))
                .andExpect(jsonPath("$.items[*].lastName", contains("Zzsi")))
                .andExpect(jsonPath("$.total").value(1));
    }

    @Test
    void list_byCategoryWithoutMembers_isEmpty() throws Exception {
        find(inCategory())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(0)))
                .andExpect(jsonPath("$.total").value(0));
    }

    // ---- Paginado -----------------------------------------------------------------

    @Test
    void list_isPaginated_withTheTotalOfMatches() throws Exception {
        for (int i = 0; i < 27; i++) {
            insertMember(insertPerson("Socio", "Zz%02d".formatted(i), null), nextNumber++, categoryId, null);
        }

        find(inCategory())
                .andExpect(jsonPath("$.items", hasSize(25)))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(25))
                .andExpect(jsonPath("$.total").value(27));
        find(inCategory().param("page", "1"))
                .andExpect(jsonPath("$.items[*].lastName", contains("Zz25", "Zz26")))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.total").value(27));
        find(inCategory().param("size", "50"))
                .andExpect(jsonPath("$.items", hasSize(27)))
                .andExpect(jsonPath("$.size").value(50));
    }

    // ---- Errores ------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource({
            "status, DELETED, status",
            "status, active, status",
            "sort, lastName, sort",
            "direction, up, direction",
            "page, -1, page",
            "page, abc, page",
            "size, 30, size",
            "categoryId, abc, categoryId",
            "categoryId, 2147483647, categoryId"
    })
    void list_invalidParameter_isValidationError(String name, String value, String field) throws Exception {
        find(get(URL).param(name, value))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.details.fields", contains(field)));
    }

    @Test
    void list_admin_canSeeIt() throws Exception {
        insertMember("Juan", "Zzpérez", "90000001");

        mvc.perform(inCategory().session(login("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1));
    }

    @ParameterizedTest
    @ValueSource(strings = {"GATEKEEPER", "TEACHER", "MEMBER", "ACCOUNTANT", "COLLECTOR"})
    void list_otherRoles_areForbidden(String role) throws Exception {
        mvc.perform(get(URL).session(login(role)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void list_withoutSession_isUnauthenticated() throws Exception {
        mvc.perform(get(URL))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    // ---- Datos de prueba -----------------------------------------------------

    private MockHttpServletRequestBuilder inCategory() {
        return get(URL).param("categoryId", String.valueOf(categoryId));
    }

    private MockHttpServletRequestBuilder param(String name, int value) {
        return get(URL).param(name, String.valueOf(value));
    }

    private ResultActions find(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.session(session));
    }

    private int insertCategory(String name, boolean active) {
        return jdbc.queryForObject("INSERT INTO member_categories (name, is_active) VALUES (?, ?) RETURNING id",
                Integer.class, name, active);
    }

    private int insertPerson(String firstName, String lastName, String document) {
        return jdbc.queryForObject(
                "INSERT INTO people (first_name, last_name, document_number) VALUES (?, ?, ?) RETURNING id",
                Integer.class, firstName, lastName, document);
    }

    private int insertMember(String firstName, String lastName, String document) {
        return insertMember(insertPerson(firstName, lastName, document), nextNumber++, categoryId, null);
    }

    private int insertMember(int personId, int memberNumber, int category, LocalDate leftOn) {
        return jdbc.queryForObject("""
                INSERT INTO members (person_id, member_number, member_category_id, status, joined_on, left_on)
                VALUES (?, ?, ?, ?::member_status, DATE '2016-04-03', ?) RETURNING id
                """, Integer.class, personId, memberNumber, category, leftOn == null ? "ACTIVE" : "INACTIVE",
                leftOn);
    }

    private MockHttpSession login(String role) throws Exception {
        String email = "listado." + role.toLowerCase() + "@test.com";
        Integer personId = jdbc.queryForObject(
                "INSERT INTO people (first_name, last_name) VALUES ('Usuario', ?) RETURNING id", Integer.class, role);
        Integer userId = jdbc.queryForObject(
                "INSERT INTO users (person_id, email, password_hash) VALUES (?, ?, ?) RETURNING id",
                Integer.class, personId, email, passwordEncoder.encode(PASSWORD));
        jdbc.update("INSERT INTO user_roles (user_id, role) VALUES (?, ?::user_role)", userId, role);

        Cookie xsrf = mvc.perform(get("/api/auth/me")).andReturn().getResponse().getCookie("XSRF-TOKEN");
        MvcResult result = mvc.perform(post("/api/auth/login")
                        .cookie(xsrf)
                        .header("X-XSRF-TOKEN", xsrf.getValue())
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("email", email)
                        .param("password", PASSWORD))
                .andExpect(status().isNoContent())
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }
}
