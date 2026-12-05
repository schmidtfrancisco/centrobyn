package ar.org.centroblancoynegro.gestion.clubsettings;

import ar.org.centroblancoynegro.gestion.clubsettings.ClubSettingsDtos.ClubSettingsRequest;
import ar.org.centroblancoynegro.gestion.clubsettings.ClubSettingsDtos.ClubSettingsResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Configuración del club (US-99). Solo el administrador (ver {@code SecurityConfig}).
 * No hay alta ni baja: la fila la crea una migración al instalar el sistema.
 */
@RestController
@RequestMapping(ClubSettingsController.PATH)
public class ClubSettingsController {

    public static final String PATH = "/api/club-settings";

    private final ClubSettingsService service;

    public ClubSettingsController(ClubSettingsService service) {
        this.service = service;
    }

    @GetMapping
    public ClubSettingsResponse get() {
        return service.get();
    }

    @PutMapping
    public ClubSettingsResponse update(@RequestBody ClubSettingsRequest request) {
        return service.update(request);
    }
}
