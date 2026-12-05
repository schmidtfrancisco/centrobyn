package ar.org.centroblancoynegro.gestion.users;

import ar.org.centroblancoynegro.gestion.auth.AuthenticatedUser;
import ar.org.centroblancoynegro.gestion.users.UserDtos.CreateUserRequest;
import ar.org.centroblancoynegro.gestion.users.UserDtos.UpdateUserRequest;
import ar.org.centroblancoynegro.gestion.users.UserDtos.UserResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;

/**
 * Usuarios y roles (US-96). Solo el administrador (ver {@code SecurityConfig}).
 * No hay baja física: un usuario se desactiva.
 */
@RestController
@RequestMapping(UserController.PATH)
public class UserController {

    public static final String PATH = "/api/users";

    private final UserService service;

    public UserController(UserService service) {
        this.service = service;
    }

    @GetMapping
    public List<UserResponse> findAll() {
        return service.findAll();
    }

    @PostMapping
    public ResponseEntity<UserResponse> create(@RequestBody CreateUserRequest request) {
        UserResponse created = service.create(request);
        return ResponseEntity.created(URI.create(PATH + "/" + created.id())).body(created);
    }

    @PutMapping("/{id}")
    public UserResponse update(@PathVariable Integer id, @RequestBody UpdateUserRequest request,
                               @AuthenticationPrincipal AuthenticatedUser currentUser) {
        return service.update(id, request, currentUser.getId());
    }

    @PostMapping("/{id}/deactivate")
    public UserResponse deactivate(@PathVariable Integer id,
                                   @AuthenticationPrincipal AuthenticatedUser currentUser) {
        return service.deactivate(id, currentUser.getId());
    }

    @PostMapping("/{id}/reactivate")
    public UserResponse reactivate(@PathVariable Integer id) {
        return service.reactivate(id);
    }

    @PostMapping("/{id}/unlock")
    public UserResponse unlock(@PathVariable Integer id) {
        return service.unlock(id);
    }

    @PostMapping("/{id}/send-link")
    public UserResponse sendLink(@PathVariable Integer id) {
        return service.sendLink(id);
    }
}
