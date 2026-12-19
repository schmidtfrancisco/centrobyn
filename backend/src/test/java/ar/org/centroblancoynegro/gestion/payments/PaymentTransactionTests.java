package ar.org.centroblancoynegro.gestion.payments;

import ar.org.centroblancoynegro.gestion.auth.AuthenticatedUser;
import ar.org.centroblancoynegro.gestion.charges.ChargeCancelDtos.CancelChargeRequest;
import ar.org.centroblancoynegro.gestion.charges.ChargeCancelDtos.CancelledChargeResponse;
import ar.org.centroblancoynegro.gestion.charges.ChargeCancelService;
import ar.org.centroblancoynegro.gestion.charges.ChargeStatus;
import ar.org.centroblancoynegro.gestion.checks.CheckDtos.CheckRequest;
import ar.org.centroblancoynegro.gestion.checks.CheckRepository;
import ar.org.centroblancoynegro.gestion.config.ClockConfig;
import ar.org.centroblancoynegro.gestion.emails.EmailOutbox;
import ar.org.centroblancoynegro.gestion.payments.PaymentDtos.PaymentRequest;
import ar.org.centroblancoynegro.gestion.payments.PaymentDtos.PaymentResponse;
import ar.org.centroblancoynegro.gestion.users.UserRole;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;

/**
 * US-51: si el cobro falla en el medio no queda nada ni se consume el número, y
 * los cobros simultáneos no repiten número ni cobran dos veces. Tampoco se cobra
 * un cargo que se está anulando, ni al revés (US-46), ni se
 * registra dos veces el mismo cheque (US-59). Sin la transacción del
 * test; por eso borra lo que crea y repone el talonario.
 */
@SpringBootTest
class PaymentTransactionTests {

    private static final String NAME = "Transacción US-51";
    private static final int YEAR = 2098;
    /** Bien lejos de los números que pueda haber en la base de tests. */
    private static final long LAST_RECEIPT = 800_000;

    @Autowired
    PaymentService service;

    @Autowired
    ChargeCancelService cancellations;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate transaction;

    @MockitoSpyBean
    EmailOutbox outbox;

    @MockitoSpyBean
    CheckRepository checks;

    private long previousReceipt;
    private AuthenticatedUser user;
    private int personId;
    private int categoryId;
    private int conceptId;
    private int periodId;
    private int memberId;
    private int methodId;
    private int accountId;
    private int checkMethodId;
    private int checkAccountId;
    private long first;
    private long second;

    @BeforeEach
    void setUp() {
        previousReceipt = lastReceipt();
        jdbc.update("UPDATE club_settings SET last_desk_receipt_number = ?", LAST_RECEIPT);
        personId = jdbc.queryForObject("""
                INSERT INTO people (first_name, last_name, email) VALUES ('Ana', ?, 'ana@us51.test') RETURNING id
                """, Integer.class, NAME);
        int userId = jdbc.queryForObject(
                "INSERT INTO users (person_id, email) VALUES (?, 'transaccion@us51.test') RETURNING id",
                Integer.class, personId);
        user = new AuthenticatedUser(userId, "transaccion@us51.test", "Ana", NAME, Set.of(UserRole.STAFF), true, null);
        categoryId = jdbc.queryForObject("INSERT INTO member_categories (name) VALUES (?) RETURNING id",
                Integer.class, NAME);
        conceptId = jdbc.queryForObject("""
                INSERT INTO billable_concepts (code, name, charge_type, income_account_id)
                VALUES ('US51T', ?, 'OTHER', (SELECT id FROM accounts WHERE is_postable ORDER BY id LIMIT 1)) RETURNING id
                """, Integer.class, NAME);
        periodId = jdbc.queryForObject(
                "INSERT INTO billing_periods (year, month, due_date) VALUES (?, 1, DATE '2098-01-10') RETURNING id",
                Integer.class, YEAR);
        memberId = jdbc.queryForObject("""
                INSERT INTO members (person_id, member_number, member_category_id, status, joined_on)
                VALUES (?, 994851, ?, 'ACTIVE', DATE '2020-01-01') RETURNING id
                """, Integer.class, personId, categoryId);
        methodId = jdbc.queryForObject("INSERT INTO payment_methods (name) VALUES (?) RETURNING id",
                Integer.class, NAME);
        accountId = jdbc.queryForObject("""
                INSERT INTO financial_accounts (name, account_type, account_id)
                VALUES (?, 'CASH', (SELECT id FROM accounts WHERE is_postable ORDER BY id LIMIT 1)) RETURNING id
                """, Integer.class, NAME);
        checkMethodId = jdbc.queryForObject("""
                INSERT INTO payment_methods (name, financial_account_type) VALUES (?, 'CHECKS') RETURNING id
                """, Integer.class, NAME + " cheque");
        checkAccountId = jdbc.queryForObject("""
                INSERT INTO financial_accounts (name, account_type, account_id)
                VALUES (?, 'CHECKS', (SELECT id FROM accounts WHERE is_postable ORDER BY id LIMIT 1)) RETURNING id
                """, Integer.class, NAME + " cheques");
        first = charge();
        second = charge();
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM email_deliveries WHERE to_address = 'ana@us51.test'");
        jdbc.update("DELETE FROM charges WHERE member_id = ?", memberId);
        jdbc.update("DELETE FROM checks WHERE bank_name = ?", NAME);
        jdbc.update("DELETE FROM payments WHERE financial_account_id IN (?, ?)", accountId, checkAccountId);
        jdbc.update("DELETE FROM financial_accounts WHERE id IN (?, ?)", accountId, checkAccountId);
        jdbc.update("DELETE FROM payment_methods WHERE id IN (?, ?)", methodId, checkMethodId);
        jdbc.update("DELETE FROM billing_periods WHERE id = ?", periodId);
        jdbc.update("DELETE FROM members WHERE id = ?", memberId);
        jdbc.update("DELETE FROM billable_concepts WHERE id = ?", conceptId);
        jdbc.update("DELETE FROM member_categories WHERE id = ?", categoryId);
        jdbc.update("DELETE FROM users WHERE id = ?", user.getId());
        jdbc.update("DELETE FROM people WHERE id = ?", personId);
        jdbc.update("UPDATE club_settings SET last_desk_receipt_number = ?", previousReceipt);
    }

    @Test
    void ifItFailsAtTheEnd_nothingIsLeft_andTheNumberIsNotConsumed() {
        doThrow(new IllegalStateException("Falla simulada")).when(outbox)
                .enqueueReceipt(anyLong(), any(), any(), any());

        assertThatThrownBy(() -> pay(first, second)).hasMessage("Falla simulada");

        assertThat(payments()).isZero();
        assertThat(pending()).isEqualTo(2);
        assertThat(lastReceipt()).isEqualTo(LAST_RECEIPT);
    }

    @Test
    void twoPaymentsAtTheSameTime_getConsecutiveNumbers() throws Exception {
        String[] number = new String[1];
        CompletableFuture<PaymentResponse> other = transaction.execute(status -> {
            number[0] = pay(first).receiptNumber();
            return meanwhile(() -> pay(second));
        });

        assertThat(number[0]).isEqualTo("S-800001");
        assertThat(other.get(10, TimeUnit.SECONDS).receiptNumber()).isEqualTo("S-800002");
    }

    @Test
    void ifTheFirstIsUndone_theOtherTakesItsNumber() throws Exception {
        CompletableFuture<PaymentResponse> other = transaction.execute(status -> {
            pay(first);
            status.setRollbackOnly();
            return meanwhile(() -> pay(second));
        });

        assertThat(other.get(10, TimeUnit.SECONDS).receiptNumber()).isEqualTo("S-800001");
    }

    @Test
    void theSameChargeAtTheSameTime_isPaidOnlyOnce() {
        CompletableFuture<PaymentResponse> other = transaction.execute(status -> {
            pay(first);
            return meanwhile(() -> pay(second, first));
        });

        assertThatThrownBy(() -> other.get(10, TimeUnit.SECONDS)).cause()
                .isInstanceOfSatisfying(ApiException.class, exception -> {
                    assertThat(exception.getProblem().code()).isEqualTo("CHARGE_NOT_PENDING");
                    assertThat(exception.getProblem().details()).containsEntry("chargeIds", List.of(first));
                });
        assertThat(payments()).isEqualTo(1);
        assertThat(pending()).isEqualTo(1);
        assertThat(lastReceipt()).isEqualTo(LAST_RECEIPT + 1);
    }

    @Test
    void cancellingWhileItIsBeingPaid_isRejected() {
        CompletableFuture<CancelledChargeResponse> other = transaction.execute(status -> {
            pay(first);
            return meanwhile(() -> cancel(first));
        });

        assertNotPending(other, "status", ChargeStatus.PAID);
        assertThat(payments()).isEqualTo(1);
    }

    @Test
    void payingWhileItIsBeingCancelled_isRejected() {
        CompletableFuture<PaymentResponse> other = transaction.execute(status -> {
            cancel(first);
            return meanwhile(() -> pay(first));
        });

        assertNotPending(other, "chargeIds", List.of(first));
        assertThat(payments()).isZero();
    }

    @Test
    void ifTheCheckFails_nothingIsLeft_andTheNumberIsNotConsumed() {
        doThrow(new IllegalStateException("Falla simulada")).when(checks)
                .insertFromPayment(any(), anyLong(), anyInt());

        assertThatThrownBy(() -> payWithCheck(first)).hasMessage("Falla simulada");

        assertNothingLeft();
    }

    @Test
    void ifItFailsAfterTheCheck_theCheckIsNotLeftEither() {
        doThrow(new IllegalStateException("Falla simulada")).when(outbox)
                .enqueueReceipt(anyLong(), any(), any(), any());

        assertThatThrownBy(() -> payWithCheck(first)).hasMessage("Falla simulada");

        assertNothingLeft();
    }

    @Test
    void theSameCheckAtTheSameTime_isRegisteredOnlyOnce() {
        CompletableFuture<PaymentResponse> other = transaction.execute(status -> {
            payWithCheck(first);
            return meanwhile(() -> payWithCheck(second));
        });

        assertThatThrownBy(() -> other.get(10, TimeUnit.SECONDS)).cause()
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.getProblem().code()).isEqualTo("DUPLICATE_CHECK"));
        assertThat(payments()).isEqualTo(1);
        assertThat(checkCount()).isEqualTo(1);
        assertThat(pending()).isEqualTo(1);
        assertThat(lastReceipt()).isEqualTo(LAST_RECEIPT + 1);
    }

    private void assertNothingLeft() {
        assertThat(payments()).isZero();
        assertThat(checkCount()).isZero();
        assertThat(pending()).isEqualTo(2);
        assertThat(lastReceipt()).isEqualTo(LAST_RECEIPT);
    }

    private int checkCount() {
        return jdbc.queryForObject("SELECT count(*) FROM checks WHERE bank_name = ?", Integer.class, NAME);
    }

    private static void assertNotPending(CompletableFuture<?> operation, String detail, Object value) {
        assertThatThrownBy(() -> operation.get(10, TimeUnit.SECONDS)).cause()
                .isInstanceOfSatisfying(ApiException.class, exception -> {
                    assertThat(exception.getProblem().code()).isEqualTo("CHARGE_NOT_PENDING");
                    assertThat(exception.getProblem().details()).containsEntry(detail, value);
                });
    }

    private CancelledChargeResponse cancel(long chargeId) {
        return cancellations.cancel(chargeId, new CancelChargeRequest("Cargado dos veces"));
    }

    private PaymentResponse pay(Long... chargeIds) {
        return service.create(new PaymentRequest(memberId, List.of(chargeIds), personId, methodId, accountId,
                LocalDate.of(2026, 1, 15), null), user);
    }

    /** El mismo cheque cada vez, a la cartera. */
    private PaymentResponse payWithCheck(Long chargeId) {
        LocalDate today = LocalDate.now(ClockConfig.CLUB_ZONE);
        return service.create(new PaymentRequest(memberId, List.of(chargeId), personId, checkMethodId, checkAccountId,
                LocalDate.of(2026, 1, 15), new CheckRequest("US59-1", NAME, new BigDecimal("100"), today, today,
                false, null, null)), user);
    }

    private long charge() {
        return jdbc.queryForObject("""
                INSERT INTO charges (billing_period_id, member_id, billed_to_person_id, charge_type, concept_id,
                                     description, amount, income_account_id)
                VALUES (?, ?, ?, 'OTHER', ?, 'Cargo US-51', 100,
                        (SELECT id FROM accounts WHERE is_postable ORDER BY id LIMIT 1)) RETURNING id
                """, Long.class, periodId, memberId, personId, conceptId);
    }

    private long lastReceipt() {
        return jdbc.queryForObject("SELECT last_desk_receipt_number FROM club_settings", Long.class);
    }

    private int payments() {
        return jdbc.queryForObject("SELECT count(*) FROM payments WHERE financial_account_id IN (?, ?)",
                Integer.class, accountId, checkAccountId);
    }

    private int pending() {
        return jdbc.queryForObject("SELECT count(*) FROM charges WHERE member_id = ? AND status = 'PENDING'",
                Integer.class, memberId);
    }

    /** Empieza otra operación y espera a que quede frenada por la transacción abierta. */
    private <T> CompletableFuture<T> meanwhile(Supplier<T> operation) {
        CompletableFuture<T> other = CompletableFuture.supplyAsync(operation);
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
