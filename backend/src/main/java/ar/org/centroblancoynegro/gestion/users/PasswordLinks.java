package ar.org.centroblancoynegro.gestion.users;

import ar.org.centroblancoynegro.gestion.emails.EmailOutbox;
import ar.org.centroblancoynegro.gestion.emails.EmailTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Enlace para definir la contraseña: el de invitación (usuario sin contraseña)
 * y el de cambio (usuario con contraseña). El mecanismo es el mismo.
 *
 * <p>En {@code users.password_token} se guarda solo el hash SHA-256 del token;
 * el token viaja en el correo. Emitir uno nuevo reemplaza el hash, y eso es lo
 * que anula el enlace anterior. La contraseña actual no se toca: sigue sirviendo
 * hasta que se use el enlace. Usarlo y rechazar uno vencido es de US-95.
 */
@Component
public class PasswordLinks {

    /** Vigencia del enlace, de invitación o de cambio. */
    public static final Duration VALIDITY = Duration.ofHours(12);

    private static final int TOKEN_BYTES = 32;

    private final SecureRandom random = new SecureRandom();
    private final EmailOutbox outbox;
    private final Clock clock;
    private final String frontendUrl;

    public PasswordLinks(EmailOutbox outbox, Clock clock,
                         @Value("${app.frontend-url}") String frontendUrl) {
        this.outbox = outbox;
        this.clock = clock;
        this.frontendUrl = frontendUrl.endsWith("/") ? frontendUrl.substring(0, frontendUrl.length() - 1)
                : frontendUrl;
    }

    /** Emite un enlace nuevo y encola el correo al correo del usuario, con la plantilla según su estado. */
    public void send(User user) {
        String token = newToken();
        Instant expires = Instant.now(clock).plus(VALIDITY);
        user.issuePasswordToken(hash(token), expires);

        boolean invitation = !user.hasPassword();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("firstName", user.getPerson().getFirstName());
        payload.put("link", frontendUrl + "/definir-contrasena?token=" + token);
        payload.put("expiresAt", expires.toString());
        outbox.enqueue(user.getEmail(),
                invitation ? "Te damos la bienvenida al sistema del club" : "Cambiá tu contraseña",
                invitation ? EmailTemplate.INVITATION : EmailTemplate.PASSWORD_RESET,
                payload);
    }

    /** SHA-256 en hexadecimal: lo que se guarda y contra lo que se compara el token recibido. */
    public static String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private String newToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
