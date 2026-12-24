package ar.org.centroblancoynegro.gestion.enrollments;

import ar.org.centroblancoynegro.gestion.disciplinegroups.DisciplineGroupService;
import ar.org.centroblancoynegro.gestion.enrollments.EnrollmentDtos.CreateEnrollmentRequest;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

/**
 * US-29: lo que se valida sigue valiendo al guardar, aunque otra persona esté
 * cambiando lo mismo. Sin la transacción del test; por eso borra lo que crea.
 */
@SpringBootTest
class EnrollmentConcurrencyTests {

    private static final String NAME = "Concurrencia US-29";

    @Autowired
    EnrollmentCreationService service;

    @Autowired
    DisciplineGroupService groups;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate transaction;

    private int personId;
    private int categoryId;
    private int memberId;
    private int disciplineId;
    private int groupId;

    @BeforeEach
    void setUp() {
        personId = jdbc.queryForObject("INSERT INTO people (first_name, last_name) VALUES ('Ana', ?) RETURNING id",
                Integer.class, NAME);
        categoryId = jdbc.queryForObject("INSERT INTO member_categories (name) VALUES (?) RETURNING id",
                Integer.class, NAME);
        memberId = jdbc.queryForObject("""
                INSERT INTO members (person_id, member_number, member_category_id, status, joined_on)
                VALUES (?, 992929, ?, 'ACTIVE', DATE '2020-01-01') RETURNING id
                """, Integer.class, personId, categoryId);
        disciplineId = jdbc.queryForObject(
                "INSERT INTO disciplines (name, icon) VALUES (?, 'tabler:swimming') RETURNING id", Integer.class, NAME);
        groupId = jdbc.queryForObject(
                "INSERT INTO discipline_groups (discipline_id, name) VALUES (?, 'Uno') RETURNING id", Integer.class,
                disciplineId);
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM enrollments WHERE member_id = ?", memberId);
        jdbc.update("DELETE FROM discipline_groups WHERE id = ?", groupId);
        jdbc.update("DELETE FROM disciplines WHERE id = ?", disciplineId);
        jdbc.update("DELETE FROM members WHERE id = ?", memberId);
        jdbc.update("DELETE FROM member_categories WHERE id = ?", categoryId);
        jdbc.update("DELETE FROM people WHERE id = ?", personId);
    }

    @Test
    void enrollingTwiceAtTheSameTime_savesOnlyOne() throws Exception {
        CompletableFuture<Throwable> second = transaction.execute(status -> {
            enroll();
            return meanwhile(this::enroll);
        });
        assertThat(codeOf(second)).isEqualTo("ALREADY_ENROLLED");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM enrollments WHERE member_id = ?", Integer.class,
                memberId)).isEqualTo(1);
    }

    @Test
    void enrolling_whileTheDisciplineIsBeingDeactivated_isRejected() throws Exception {
        CompletableFuture<Throwable> second = transaction.execute(status -> {
            jdbc.update("UPDATE disciplines SET is_active = false WHERE id = ?", disciplineId);
            return meanwhile(this::enroll);
        });
        assertThat(codeOf(second)).isEqualTo("GROUP_INACTIVE");
    }

    @Test
    void enrolling_whileTheGroupIsBeingDeactivated_isRejected() throws Exception {
        CompletableFuture<Throwable> enrollment = transaction.execute(status -> {
            groups.deactivate(groupId);
            return meanwhile(this::enroll);
        });
        assertThat(codeOf(enrollment)).isEqualTo("GROUP_INACTIVE");
    }

    @Test
    void deactivating_whileAnEnrollmentIsBeingCreated_isRejected() throws Exception {
        CompletableFuture<Throwable> deactivation = transaction.execute(status -> {
            enroll();
            return meanwhile(() -> groups.deactivate(groupId));
        });
        assertThat(codeOf(deactivation)).isEqualTo("GROUP_HAS_ACTIVE_ENROLLMENTS");
    }

    private void enroll() {
        service.create(new CreateEnrollmentRequest(memberId, groupId, LocalDate.of(2026, 1, 1), null));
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
