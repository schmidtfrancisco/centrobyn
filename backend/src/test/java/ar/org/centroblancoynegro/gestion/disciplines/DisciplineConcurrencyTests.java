package ar.org.centroblancoynegro.gestion.disciplines;

import ar.org.centroblancoynegro.gestion.disciplines.DisciplineDtos.DisciplineRequest;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import org.junit.jupiter.api.AfterEach;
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
 * Dos altas a la vez con el mismo nombre: la segunda no ve a la primera al
 * validar y choca con el índice único. Tiene que recibir el mismo rechazo que
 * si la hubiera visto. No es transaccional, así que borra lo que crea.
 */
@SpringBootTest
class DisciplineConcurrencyTests {

    private static final String NAME = "Disciplina simultánea";

    @Autowired
    DisciplineService service;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate transaction;

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM disciplines WHERE name = ?", NAME);
    }

    @Test
    void create_whileAnotherWithTheSameNameIsBeingSaved_isADuplicate() throws Exception {
        CompletableFuture<Throwable> second = transaction.execute(status -> {
            jdbc.update("INSERT INTO disciplines (name, icon) VALUES (?, 'lucide:trophy')", NAME);
            CompletableFuture<Throwable> other = CompletableFuture.supplyAsync(() -> catchThrowable(
                    () -> service.create(new DisciplineRequest(null, NAME, null, "lucide:trophy", "#15803D",
                            null, null))));
            waitUntilBlocked();
            return other;
        });

        assertThat(second.get(10, TimeUnit.SECONDS)).isInstanceOfSatisfying(ApiException.class, exception -> {
            assertThat(exception.getProblem().code()).isEqualTo("DUPLICATE_VALUE");
            assertThat(exception.getProblem().details()).containsEntry("fields", List.of("name"));
        });
    }

    /** Espera a que la otra alta quede frenada en el índice único, esperando a esta transacción. */
    private void waitUntilBlocked() {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < deadline) {
            if (Boolean.TRUE.equals(jdbc.queryForObject(
                    "SELECT EXISTS (SELECT 1 FROM pg_locks WHERE NOT granted)", Boolean.class))) {
                return;
            }
            Thread.onSpinWait();
        }
        throw new IllegalStateException("La segunda alta no llegó a intentar guardar");
    }
}
