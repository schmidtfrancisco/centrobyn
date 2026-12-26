package ar.org.centroblancoynegro.gestion.payments;

import ar.org.centroblancoynegro.gestion.payments.PaymentDtos.NamedReference;
import com.fasterxml.jackson.annotation.JsonUnwrapped;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

final class PaymentQueryDtos {
    private PaymentQueryDtos() {
    }

    enum Status {
        ACTIVE("Vigente"), CANCELLED("Anulado");

        final String label;

        Status(String label) {
            this.label = label;
        }
    }

    enum Match { PAYER, CHARGES, BOTH }

    record Member(int id, int memberNumber, String name) {}
    record Cancellation(LocalDate cancelledOn, String reason, NamedReference cancelledBy) {}
    record Item(long id, String receiptNumber, LocalDate paidOn, BigDecimal total, Status status,
                NamedReference payer, NamedReference paymentMethod, NamedReference financialAccount,
                List<Member> members, Match matchedBy, Cancellation cancellation) {}
    record Charge(long id, Member member, String description, BigDecimal amount) {}
    record Check(String number, String bank, BigDecimal amount) {}
    record Detail(@JsonUnwrapped Item item, List<Charge> charges, List<Check> checks, Integer payerMemberId) {}
    record Breakdown(int id, String name, BigDecimal amount) {}
    record Totals(BigDecimal amount, List<Breakdown> byPaymentMethod, List<Breakdown> byFinancialAccount) {}
    record Page(List<Item> items, int page, int size, long total, Totals totals) {}
}
