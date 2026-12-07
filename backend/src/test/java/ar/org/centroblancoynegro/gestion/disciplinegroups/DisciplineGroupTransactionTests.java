package ar.org.centroblancoynegro.gestion.disciplinegroups;

import ar.org.centroblancoynegro.gestion.disciplinegroups.DisciplineGroupDtos.CreateDisciplineGroupRequest;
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
import static org.mockito.Mockito.doThrow;

/**
 * US-19: el alta es todo o nada, y lo que se valida sigue valiendo al guardar.
 * Sin la transacción del test, para ver lo que realmente quedó guardado; por
 * eso borra lo que crea.
 */
@SpringBootTest
class DisciplineGroupTransactionTests {

    private static final String DISCIPLINE = "Disciplina de transacciones US-19";
    private static final String CATEGORY = "Categoría de transacciones US-19";

    @Autowired
    DisciplineGroupService service;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate transaction;

    @MockitoSpyBean
    GroupBillingRepository billing;

    private int disciplineId;
    private Integer previousCategoryId;

    @BeforeEach
    void setUp() {
        disciplineId = jdbc.queryForObject(
                "INSERT INTO disciplines (name, icon) VALUES (?, 'lucide:trophy') RETURNING id",
                Integer.class, DISCIPLINE);
        Integer categoryId = jdbc.queryForObject("INSERT INTO member_categories (name) VALUES (?) RETURNING id",
                Integer.class, CATEGORY);
        previousCategoryId = jdbc.queryForObject("SELECT special_price_default_category FROM club_settings",
                Integer.class);
        jdbc.update("UPDATE club_settings SET special_price_default_category = ?", categoryId);
    }

    @AfterEach
    void cleanUp() {
        String groups = "(SELECT id FROM discipline_groups WHERE discipline_id = ?)";
        jdbc.update("DELETE FROM billable_concepts WHERE discipline_group_id IN " + groups, disciplineId);
        jdbc.update("DELETE FROM group_billing_months WHERE discipline_group_id IN " + groups, disciplineId);
        jdbc.update("DELETE FROM discipline_groups WHERE discipline_id = ?", disciplineId);
        jdbc.update("DELETE FROM disciplines WHERE id = ?", disciplineId);
        jdbc.update("UPDATE club_settings SET special_price_default_category = ?", previousCategoryId);
        jdbc.update("DELETE FROM member_categories WHERE name = ?", CATEGORY);
    }

    @Test
    void create_whenTheMonthsFail_doesNotLeaveTheGroup() {
        doThrow(new IllegalStateException("Falla simulada")).when(billing).createMonths(any(), any());
        assertThatThrownBy(() -> service.create(request("Sub-14"))).hasMessageContaining("Falla simulada");
        assertThat(groupsCount()).isZero();
    }

    @Test
    void create_whenTheConceptsFail_doesNotLeaveTheGroup() {
        doThrow(new IllegalStateException("Falla simulada")).when(billing)
                .createConcepts(any(), any(), any(), any());
        assertThatThrownBy(() -> service.create(request("Sub-14"))).hasMessageContaining("Falla simulada");
        assertThat(groupsCount()).isZero();
    }

    @Test
    void create_whileAnotherWithTheSameNameIsBeingCreated_isADuplicate() throws Exception {
        CompletableFuture<Throwable> second = transaction.execute(status -> {
            service.create(request("Sub-14"));
            return createMeanwhile("SUB-14");
        });
        assertThat(codeOf(second)).isEqualTo("DUPLICATE_VALUE");
        assertThat(groupsCount()).isEqualTo(1);
    }

    @Test
    void create_whileTheDisciplineIsBeingDeactivated_isRejected() throws Exception {
        CompletableFuture<Throwable> second = transaction.execute(status -> {
            jdbc.update("UPDATE disciplines SET is_active = false WHERE id = ?", disciplineId);
            return createMeanwhile("Sub-14");
        });
        assertThat(codeOf(second)).isEqualTo("DISCIPLINE_INACTIVE");
        assertThat(groupsCount()).isZero();
    }

    /** Empieza otra alta y espera a que quede frenada por la transacción abierta. */
    private CompletableFuture<Throwable> createMeanwhile(String name) {
        CompletableFuture<Throwable> other =
                CompletableFuture.supplyAsync(() -> catchThrowable(() -> service.create(request(name))));
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < deadline) {
            if (Boolean.TRUE.equals(jdbc.queryForObject(
                    "SELECT EXISTS (SELECT 1 FROM pg_locks WHERE NOT granted)", Boolean.class))) {
                return other;
            }
            Thread.onSpinWait();
        }
        throw new IllegalStateException("La segunda alta no quedó esperando");
    }

    private static String codeOf(CompletableFuture<Throwable> result) throws Exception {
        Throwable thrown = result.get(10, TimeUnit.SECONDS);
        assertThat(thrown).isInstanceOf(ApiException.class);
        return ((ApiException) thrown).getProblem().code();
    }

    private CreateDisciplineGroupRequest request(String name) {
        return new CreateDisciplineGroupRequest(disciplineId, name, null, null, null, null, null, null,
                List.of(3, 4));
    }

    private int groupsCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM discipline_groups WHERE discipline_id = ?",
                Integer.class, disciplineId);
    }
}
