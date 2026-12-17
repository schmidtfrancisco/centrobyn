package ar.org.centroblancoynegro.gestion.emails;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.util.Map;

/**
 * Cola de correos salientes ({@code email_deliveries}). El correo no se manda
 * acá: se encola en la misma transacción que lo origina, como {@code PENDING},
 * y lo envía un proceso aparte (patrón outbox).
 */
@Component
public class EmailOutbox {

    private final JdbcTemplate jdbc;
    private final JsonMapper jsonMapper;

    public EmailOutbox(JdbcTemplate jdbc, JsonMapper jsonMapper) {
        this.jdbc = jdbc;
        this.jsonMapper = jsonMapper;
    }

    /**
     * @param template qué cuerpo arma el proceso que envía ({@link EmailTemplate})
     * @param payload  los datos para armar el cuerpo; se guardan como JSON
     */
    public void enqueue(String toAddress, String subject, EmailTemplate template, Map<String, Object> payload) {
        insert(toAddress, subject, template, payload, null);
    }

    /** El recibo de un pago: queda enlazado al pago, para poder saber si llegó. */
    public void enqueueReceipt(long paymentId, String toAddress, String subject, Map<String, Object> payload) {
        insert(toAddress, subject, EmailTemplate.RECEIPT, payload, paymentId);
    }

    private void insert(String toAddress, String subject, EmailTemplate template, Map<String, Object> payload,
                        Long paymentId) {
        jdbc.update("""
                INSERT INTO email_deliveries (to_address, subject, template, payload, payment_id)
                VALUES (?, ?, ?, ?, ?)
                """, toAddress, subject, template.name(), jsonMapper.writeValueAsString(payload), paymentId);
    }
}
