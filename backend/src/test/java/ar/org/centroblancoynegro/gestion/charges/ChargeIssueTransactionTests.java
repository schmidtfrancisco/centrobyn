package ar.org.centroblancoynegro.gestion.charges;

import ar.org.centroblancoynegro.gestion.charges.ChargeIssueDtos.IssueRequest;
import ar.org.centroblancoynegro.gestion.charges.ChargeIssueDtos.PeriodRequest;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doCallRealMethod;

/**
 * US-48: si la emisión falla en el medio no queda ningún cargo, y dos emisiones
 * simultáneas no duplican. Sin la transacción del test; por eso borra lo que crea.
 */
@SpringBootTest
class ChargeIssueTransactionTests {

    private static final String NAME = "Transacción US-48";
    private static final int YEAR = 2097;

    @Autowired
    ChargeIssueService service;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate transaction;

    @MockitoSpyBean
    ChargeIssueRepository charges;

    private int personId;
    private int categoryId;
    private int conceptId;
    private int memberId;

    @BeforeEach
    void setUp() {
        personId = jdbc.queryForObject("INSERT INTO people (first_name, last_name) VALUES ('Ana', ?) RETURNING id",
                Integer.class, NAME);
        categoryId = jdbc.queryForObject("""
                INSERT INTO member_categories (name, income_account_id)
                VALUES (?, (SELECT id FROM accounts WHERE is_postable AND is_active ORDER BY id LIMIT 1)) RETURNING id
                """, Integer.class, NAME);
        conceptId = jdbc.queryForObject("""
                INSERT INTO billable_concepts (charge_type, member_category_id, is_default)
                VALUES ('MEMBERSHIP', ?, true) RETURNING id
                """, Integer.class, categoryId);
        jdbc.update("INSERT INTO concept_prices (concept_id, amount, valid_from) VALUES (?, 100, DATE '2020-01-01')",
                conceptId);
        memberId = jdbc.queryForObject("""
                INSERT INTO members (person_id, member_number, member_category_id, status, joined_on)
                VALUES (?, 994848, ?, 'ACTIVE', DATE '2020-01-01') RETURNING id
                """, Integer.class, personId, categoryId);
        jdbc.update("INSERT INTO billing_periods (year, month, due_date) VALUES (2097, 1, DATE '2097-01-10'), "
                + "(2097, 2, DATE '2097-02-10')");
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM charges WHERE member_id = ?", memberId);
        jdbc.update("DELETE FROM billing_periods WHERE year = ?", YEAR);
        jdbc.update("DELETE FROM members WHERE id = ?", memberId);
        jdbc.update("DELETE FROM concept_prices WHERE concept_id = ?", conceptId);
        jdbc.update("DELETE FROM billable_concepts WHERE id = ?", conceptId);
        jdbc.update("DELETE FROM member_categories WHERE id = ?", categoryId);
        jdbc.update("DELETE FROM people WHERE id = ?", personId);
    }

    @Test
    void whenTheSecondMonthFails_theFirstIsNotIssuedEither() {
        doCallRealMethod().doThrow(new IllegalStateException("Falla simulada")).when(charges).insert(any());

        assertThatThrownBy(this::issue).hasMessage("Falla simulada");

        assertThat(count()).isZero();
    }

    @Test
    void issuingTwiceAtTheSameTime_emitsOnlyOnce() throws Exception {
        CompletableFuture<Throwable> second = transaction.execute(status -> {
            issue();
            return meanwhile(this::issue);
        });
        Throwable thrown = second.get(10, TimeUnit.SECONDS);
        assertThat(thrown).isInstanceOf(ApiException.class);
        assertThat(((ApiException) thrown).getProblem().code()).isEqualTo("NOTHING_TO_ISSUE");
        assertThat(count()).isEqualTo(2);
    }

    private void issue() {
        service.issue(memberId, new IssueRequest(List.of(new PeriodRequest(YEAR, 1), new PeriodRequest(YEAR, 2)),
                true, List.of(), List.of(), null));
    }

    private int count() {
        return jdbc.queryForObject("SELECT count(*) FROM charges WHERE member_id = ?", Integer.class, memberId);
    }

    /** Empieza otra operación y espera a que quede frenada por la transacción abierta. */
    private CompletableFuture<Throwable> meanwhile(Runnable operation) {
        CompletableFuture<Throwable> other = CompletableFuture.supplyAsync(() -> catchThrowable(operation::run));
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < deadline) {
            if (Boolean.TRUE.equals(jdbc.queryForObject(
                    "SELECT EXISTS (SELECT 1 FROM pg_locks WHERE NOT granted)", Boolean.class))) {
                return other;
            }
            Thread.onSpinWait();
        }
        throw new IllegalStateException("La segunda operación no quedó esperando");
    }
}
