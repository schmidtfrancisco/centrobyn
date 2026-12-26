package ar.org.centroblancoynegro.gestion.members;

import ar.org.centroblancoynegro.gestion.charges.MemberAccountService;
import ar.org.centroblancoynegro.gestion.charges.MemberAccountService.AccountStatus;
import ar.org.centroblancoynegro.gestion.auth.AuthenticatedUser;
import ar.org.centroblancoynegro.gestion.members.MemberDtos.EnrollmentFeeResponse;
import ar.org.centroblancoynegro.gestion.members.MemberDtos.MemberPage;
import ar.org.centroblancoynegro.gestion.members.MemberDtos.MemberProfileResponse;
import ar.org.centroblancoynegro.gestion.members.MemberDtos.MemberRequest;
import ar.org.centroblancoynegro.gestion.members.MemberDtos.MemberResponse;
import ar.org.centroblancoynegro.gestion.members.MemberDtos.NextNumberResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;

/**
 * Socios (US-1: alta; US-2: listado; US-3: ficha; US-11: exportar). Solo secretaría y
 * administrador; ver {@code SecurityConfig}.
 */
@RestController
@RequestMapping(MemberController.PATH)
public class MemberController {

    public static final String PATH = "/api/members";

    private final MemberRegistrationService service;
    private final MemberProfileService profiles;
    private final MemberAccountService accounts;
    private final MemberListService list;
    private final MemberExportService exports;

    public MemberController(MemberRegistrationService service, MemberProfileService profiles, MemberAccountService accounts,
                            MemberListService list, MemberExportService exports) {
        this.service = service;
        this.profiles = profiles;
        this.accounts = accounts;
        this.list = list;
        this.exports = exports;
    }

    /**
     * Todo es opcional: sin nada, los socios activos por apellido y nombre, de a 25.
     * {@code status}: ACTIVE, INACTIVE o ALL. {@code sort}: memberNumber, name,
     * documentNumber, category o status. {@code direction}: asc o desc.
     */
    @GetMapping
    public MemberPage find(@RequestParam(required = false) String search,
                           @RequestParam(required = false) String status,
                           @RequestParam(required = false) Integer categoryId,
                           @RequestParam(required = false) String sort,
                           @RequestParam(required = false) String direction,
                           @RequestParam(defaultValue = "0") int page,
                           @RequestParam(defaultValue = "" + MemberListService.DEFAULT_PAGE_SIZE) int size) {
        return list.find(search, status, categoryId, sort, direction, page, size);
    }

    /**
     * El listado completo, sin paginar, como archivo. {@code format}: pdf o xlsx;
     * los demás parámetros son los de {@link #find}.
     */
    @GetMapping("/export")
    public ResponseEntity<byte[]> export(@RequestParam(required = false) String format,
                                         @RequestParam(required = false) String search,
                                         @RequestParam(required = false) String status,
                                         @RequestParam(required = false) Integer categoryId,
                                         @RequestParam(required = false) String sort,
                                         @RequestParam(required = false) String direction,
                                         @AuthenticationPrincipal AuthenticatedUser currentUser) {
        return exports.export(format, search, status, categoryId, sort, direction, currentUser).toResponse();
    }

    /** La ficha del socio, activo o dado de baja. */
    @GetMapping("/{id}")
    public MemberProfileResponse profile(@PathVariable Integer id) {
        return profiles.profile(id);
    }

    @GetMapping("/{memberId}/account-status")
    public AccountStatus accountStatus(@PathVariable Integer memberId) {
        return accounts.statusForMember(memberId);
    }

    /** El número que el alta propone: el siguiente al más alto registrado. */
    @GetMapping("/next-number")
    public NextNumberResponse nextNumber() {
        return service.nextNumber();
    }

    /** Lo que cobra hoy la inscripción. */
    @GetMapping("/enrollment-fee")
    public EnrollmentFeeResponse enrollmentFee() {
        return service.enrollmentFee();
    }

    @PostMapping
    public ResponseEntity<MemberResponse> register(@RequestBody MemberRequest request) {
        MemberResponse created = service.register(request);
        return ResponseEntity.created(URI.create(PATH + "/" + created.id())).body(created);
    }
}
