package ar.org.centroblancoynegro.gestion.dashboard;

import ar.org.centroblancoynegro.gestion.config.ClockConfig;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import(DashboardIntegrationTests.FixedClock.class)
class DashboardIntegrationTests {

    @TestConfiguration
    static class FixedClock {
        @Bean
        @Primary
        Clock fixedClock() {
            // En el club todavía es el 17 de febrero.
            return Clock.fixed(Instant.parse("2096-02-18T02:30:00Z"), ClockConfig.CLUB_ZONE);
        }
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void countsActiveMembersAtEachCutoffAndAllRegistrationsSoFarThisMonth() throws Exception {
        int category = insert("INSERT INTO member_categories (name) VALUES ('Panel') RETURNING id");
        member(category, "2095-10-31", null);
        member(category, "2095-11-01", "2095-12-31");
        member(category, "2096-02-01", "2096-02-17");
        member(category, "2096-02-17", null);
        member(category, "2096-02-18", null);

        mvc.perform(get("/api/dashboard").with(user("staff").roles("STAFF")))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {
                          "activeMembers": 2,
                          "newMembersThisMonth": 2,
                          "chargesDueSoon": 0,
                          "activeMembersByMonth": [
                            {"month": "2095-09", "count": 0},
                            {"month": "2095-10", "count": 1},
                            {"month": "2095-11", "count": 2},
                            {"month": "2095-12", "count": 1},
                            {"month": "2096-01", "count": 1},
                            {"month": "2096-02", "count": 2}
                          ]
                        }
                        """, JsonCompareMode.STRICT));
    }

    @Test
    void onlyCountsPendingChargesWithinTheInclusiveEffectiveDateRange() throws Exception {
        int category = insert("INSERT INTO member_categories (name) VALUES ('Panel') RETURNING id");
        int member = member(category, "2096-02-01", null);
        int period = insert("""
                INSERT INTO billing_periods (year, month, due_date)
                VALUES (2096, 2, DATE '2096-02-27') RETURNING id
                """);
        int account = insert("SELECT id FROM accounts WHERE is_postable ORDER BY id LIMIT 1");
        int concept = insert("""
                INSERT INTO billable_concepts (code, name, charge_type, income_account_id)
                VALUES ('PANEL', 'Panel', 'OTHER', ?) RETURNING id
                """, account);
        int method = insert("""
                INSERT INTO payment_methods (code, name) VALUES ('PANEL', 'Panel') RETURNING id
                """);
        int cash = insert("""
                INSERT INTO financial_accounts (name, account_type, account_id)
                VALUES ('Caja panel', 'CASH', ?) RETURNING id
                """, account);
        int payment = insert("""
                INSERT INTO payments (receipt_number, payment_method_id, financial_account_id, paid_on, total_amount)
                VALUES ('PANEL-1', ?, ?, DATE '2096-02-17', 100) RETURNING id
                """, method, cash);

        jdbc.update("""
                INSERT INTO charges (billing_period_id, member_id, billed_to_person_id, charge_type, concept_id,
                                     description, amount, income_account_id, due_date, status, cancelled_on, payment_id)
                SELECT ?, m.id, m.person_id, 'OTHER', ?, 'Panel', 100, ?,
                       v.due_date, v.status, v.cancelled_on, v.payment_id
                FROM members m CROSS JOIN (VALUES
                    (DATE '2096-02-17', 'PENDING'::charge_status, NULL::date, NULL::bigint),
                    (NULL, 'PENDING', NULL, NULL),
                    (DATE '2096-02-16', 'PENDING', NULL, NULL),
                    (DATE '2096-02-28', 'PENDING', NULL, NULL),
                    (NULL, 'CANCELLED', DATE '2096-02-17', NULL),
                    (NULL, 'PAID', NULL, ?)
                ) AS v(due_date, status, cancelled_on, payment_id)
                WHERE m.id = ?
                """, period, concept, account, payment, member);

        mvc.perform(get("/api/dashboard").with(user("staff").roles("STAFF")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chargesDueSoon").value(2));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "ACCOUNTANT", "STAFF"})
    void isAvailableToAllRoles(String role) throws Exception {
        mvc.perform(get("/api/dashboard").with(user("test").roles(role)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activeMembersByMonth.length()").value(6));
    }

    @Test
    void requiresAuthentication() throws Exception {
        mvc.perform(get("/api/dashboard")).andExpect(status().isUnauthorized());
    }

    private int member(int category, String joinedOn, String leftOn) {
        int person = insert("INSERT INTO people (first_name, last_name) VALUES ('Socio', 'Panel') RETURNING id");
        return insert("""
                INSERT INTO members (person_id, member_number, member_category_id, status, joined_on, left_on)
                VALUES (?, ?, ?, ?::member_status, ?::date, ?::date) RETURNING id
                """, person, 900_000 + person, category, leftOn == null ? "ACTIVE" : "INACTIVE", joinedOn, leftOn);
    }

    private int insert(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }
}
