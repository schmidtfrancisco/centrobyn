package ar.org.centroblancoynegro.gestion.cashtransactions;

import ar.org.centroblancoynegro.gestion.cashtransactions.CashTransactionDtos.CreateRequest;
import ar.org.centroblancoynegro.gestion.cashtransactions.CashTransactionDtos.Document;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Repository
public class CashTransactionRepository {

    private final JdbcTemplate jdbc;

    public CashTransactionRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    SavedTransaction insert(CreateRequest request, int userId, Instant createdAt) {
        Document document = request.document();
        return jdbc.queryForObject("""
                INSERT INTO cash_transactions
                  (direction, result_account_id, financial_account_id, payment_method_id,
                   transaction_date, description, total_amount, third_party_id, third_party_name,
                   document_type, document_number, document_date, created_by_user_id, created_at)
                VALUES (?::transaction_direction, ?, ?, ?, ?, ?, ?, ?, ?, ?::fiscal_document_type, ?, ?, ?, ?)
                RETURNING id, status::text, created_at
                """, (rs, row) -> new SavedTransaction(rs.getLong("id"), rs.getString("status"),
                        rs.getObject("created_at", OffsetDateTime.class).toInstant()),
                request.direction().name(), request.resultAccountId(), request.financialAccountId(),
                request.paymentMethodId(), request.date(), request.description(), request.amount(),
                request.thirdPartyId(), request.thirdPartyName(), document == null ? null : document.type().name(),
                document == null ? null : document.number(), document == null ? null : document.date(),
                userId, createdAt.atOffset(ZoneOffset.UTC));
    }

    record SavedTransaction(long id, String status, Instant createdAt) {
    }
}
