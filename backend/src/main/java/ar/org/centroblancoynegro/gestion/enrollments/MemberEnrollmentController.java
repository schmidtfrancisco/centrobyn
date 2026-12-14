package ar.org.centroblancoynegro.gestion.enrollments;

import ar.org.centroblancoynegro.gestion.enrollments.EnrollmentDtos.MemberEnrollmentResponse;
import ar.org.centroblancoynegro.gestion.members.MemberController;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiExceptionHandler;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Las actividades de un socio (US-31). Solo secretaría y administrador, como
 * todo {@code /api/members} ({@code SecurityConfig}).
 */
@RestController
@RequestMapping(MemberEnrollmentController.PATH)
public class MemberEnrollmentController {

    public static final String PATH = MemberController.PATH + "/{memberId}/enrollments";

    private static final String INCLUDE_CLOSED = "includeClosed";

    private final EnrollmentService service;

    public MemberEnrollmentController(EnrollmentService service) {
        this.service = service;
    }

    /**
     * Sin {@code includeClosed}, solo las vigentes. Con {@code includeClosed}
     * sin valor o con {@code true}, también las cerradas.
     */
    @GetMapping
    public List<MemberEnrollmentResponse> list(@PathVariable Integer memberId,
                                               @RequestParam MultiValueMap<String, String> params) {
        return service.listForMember(memberId, includeClosed(params));
    }

    /**
     * Se mira si el parámetro está, no solo su valor: Spring trata un valor
     * vacío como si faltara.
     */
    private static boolean includeClosed(MultiValueMap<String, String> params) {
        if (!params.containsKey(INCLUDE_CLOSED)) {
            return false;
        }
        String value = params.getFirst(INCLUDE_CLOSED);
        return switch (value == null ? "" : value.trim().toLowerCase()) {
            case "", "true" -> true;
            case "false" -> false;
            default -> throw new ApiException(ApiExceptionHandler.validationError(List.of(INCLUDE_CLOSED)));
        };
    }
}
