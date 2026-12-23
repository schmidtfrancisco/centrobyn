package ar.org.centroblancoynegro.gestion.cashtransactions;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public final class CashTransactionDtos {

    private CashTransactionDtos() {
    }

    public enum Direction { EXPENSE, INCOME }

    public enum DocumentType { FACTURA_A, FACTURA_B, FACTURA_C, RECIBO, TICKET }

    public record Document(DocumentType type, String number, LocalDate date) {
    }

    public record CreateRequest(Direction direction, LocalDate date, String description, BigDecimal amount,
                                Integer resultAccountId, Integer financialAccountId, Integer paymentMethodId,
                                Integer thirdPartyId, String thirdPartyName, Document document) {
    }

    public record AccountReference(int id, String numberCode, String name) {
    }

    public record NamedReference(int id, String name) {
    }

    public record ThirdPartyReference(int id, String legalName) {
    }

    public record CreatedTransaction(long id, Direction direction, LocalDate date, String description,
                                     BigDecimal amount, String status, AccountReference resultAccount,
                                     NamedReference financialAccount, NamedReference paymentMethod,
                                     ThirdPartyReference thirdParty, String thirdPartyName, Document document,
                                     NamedReference createdBy, Instant createdAt) {
    }
}
