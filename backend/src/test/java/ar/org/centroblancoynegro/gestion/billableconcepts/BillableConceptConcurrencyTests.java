package ar.org.centroblancoynegro.gestion.billableconcepts;

import ar.org.centroblancoynegro.gestion.billableconcepts.BillableConceptDtos.CreateConceptRequest;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

/**
 * US-79: lo que se valida sigue valiendo al guardar, aunque otra persona esté
 * cambiando lo mismo. Sin la transacción del test; por eso borra lo que crea.
 */
@SpringBootTest
class BillableConceptConcurrencyTests {

    private static final String NAME = "Concurrencia US-79";
    private static final String CODE = "ZQ-CONC-79";

    @Autowired
    BillableConceptService service;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate transaction;

    private int categoryId;
    private int generalId;

    @BeforeEach
    void setUp() {
        categoryId = jdbc.queryForObject("INSERT INTO member_categories (name) VALUES (?) RETURNING id",
                Integer.class, NAME);
        generalId = jdbc.queryForObject("""
                INSERT INTO billable_concepts (charge_type, member_category_id, is_default)
                VALUES ('MEMBERSHIP', ?, true) RETURNING id
                """, Integer.class, categoryId);
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM billable_concepts WHERE member_category_id = ? OR code = ?", categoryId, CODE);
        jdbc.update("DELETE FROM member_categories WHERE id = ?", categoryId);
    }

    @Test
    void create_whileAnotherTakesTheSameCode_tellsWhichConceptHasIt() throws Exception {
        CompletableFuture<Throwable> second = transaction.execute(status -> {
            service.create(other("Primero"));
            return meanwhile(() -> service.create(other("Segundo")));
        });
        assertThat(codeOf(second)).isEqualTo("DUPLICATE_VALUE");
    }

    @Test
    void create_whileAnotherTakesTheSameSuffix_isRejected() throws Exception {
        CompletableFuture<Throwable> second = transaction.execute(status -> {
            service.create(membership("Seguro"));
            return meanwhile(() -> service.create(membership("SEGURO")));
        });
        assertThat(codeOf(second)).isEqualTo("DUPLICATE_VALUE");
    }

    @Test
    void create_whileTheCategoryIsBeingDeactivated_isRejected() throws Exception {
        CompletableFuture<Throwable> second = transaction.execute(status -> {
            jdbc.update("UPDATE member_categories SET is_active = false WHERE id = ?", categoryId);
            return meanwhile(() -> service.create(membership("Seguro")));
        });
        assertThat(codeOf(second)).isEqualTo("CATEGORY_INACTIVE");
    }

    @Test
    void makeDefault_twiceAtTheSameTime_leavesOnlyTheLastOne() throws Exception {
        int first = service.create(membership("Uno")).id();
        int last = service.create(membership("Dos")).id();

        CompletableFuture<Throwable> second = transaction.execute(status -> {
            service.makeDefault(first);
            return meanwhile(() -> service.makeDefault(last));
        });

        assertThat(second.get(10, TimeUnit.SECONDS)).isNull();
        List<Integer> defaults = jdbc.queryForList(
                "SELECT id FROM billable_concepts WHERE member_category_id = ? AND is_default", Integer.class,
                categoryId);
        assertThat(defaults).containsExactly(last);
    }

    @Test
    void deactivate_whileItBecomesTheDefault_isRejected() throws Exception {
        int id = service.create(membership("Uno")).id();

        CompletableFuture<Throwable> second = transaction.execute(status -> {
            service.makeDefault(id);
            return meanwhile(() -> service.deactivate(id));
        });

        assertThat(codeOf(second)).isEqualTo("CANNOT_DEACTIVATE");
        assertThat(jdbc.queryForObject("SELECT is_default FROM billable_concepts WHERE id = ?", Boolean.class,
                generalId)).isFalse();
    }

    private static CreateConceptRequest other(String name) {
        return new CreateConceptRequest(ChargeType.OTHER, name, CODE, null, null, null);
    }

    private CreateConceptRequest membership(String name) {
        return new CreateConceptRequest(ChargeType.MEMBERSHIP, name, null, null, null, categoryId);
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

    private static String codeOf(CompletableFuture<Throwable> result) throws Exception {
        Throwable thrown = result.get(10, TimeUnit.SECONDS);
        assertThat(thrown).isInstanceOf(ApiException.class);
        return ((ApiException) thrown).getProblem().code();
    }
}
