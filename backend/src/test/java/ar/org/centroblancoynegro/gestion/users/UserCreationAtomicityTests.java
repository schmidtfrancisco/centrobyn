package ar.org.centroblancoynegro.gestion.users;

import ar.org.centroblancoynegro.gestion.users.UserDtos.CreateUserRequest;
import ar.org.centroblancoynegro.gestion.users.UserDtos.NewPerson;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

/**
 * US-96, atomicidad: si falla la creación del usuario después de guardar la
 * persona nueva, no queda ni la persona ni el usuario. Sin la transacción del
 * test, para ver lo que realmente quedó guardado.
 */
@SpringBootTest
class UserCreationAtomicityTests {

    private static final String DOCUMENT = "90000096";
    private static final String EMAIL = "atomicidad@us96.test";

    @Autowired
    UserService service;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoBean
    PasswordLinks passwordLinks;

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM user_roles WHERE user_id IN (SELECT id FROM users WHERE email = ?)", EMAIL);
        jdbc.update("DELETE FROM users WHERE email = ?", EMAIL);
        jdbc.update("DELETE FROM people WHERE document_number = ?", DOCUMENT);
    }

    @Test
    void create_whenTheUserFails_leavesNeitherThePersonNorTheUser() {
        doThrow(new IllegalStateException("Falla simulada al encolar la invitación"))
                .when(passwordLinks).send(any());
        CreateUserRequest request = new CreateUserRequest(null,
                new NewPerson("Rocío", "Benítez", "DNI", DOCUMENT), EMAIL, List.of("STAFF"));

        assertThatThrownBy(() -> service.create(request)).isInstanceOf(IllegalStateException.class);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM people WHERE document_number = ?",
                Integer.class, DOCUMENT)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE email = ?", Integer.class, EMAIL))
                .isZero();
    }
}
