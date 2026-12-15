package ar.org.centroblancoynegro.gestion.enrollments;

import ar.org.centroblancoynegro.gestion.disciplinegroups.DisciplineGroupController;
import ar.org.centroblancoynegro.gestion.enrollments.EnrollmentDtos.GroupEnrollmentResponse;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Los inscriptos de un grupo (US-32). Solo secretaría y administrador, como
 * todo {@code /api/discipline-groups} ({@code SecurityConfig}).
 */
@RestController
@RequestMapping(GroupEnrollmentController.PATH)
public class GroupEnrollmentController {

    public static final String PATH = DisciplineGroupController.PATH + "/{groupId}/enrollments";

    private final EnrollmentService service;

    public GroupEnrollmentController(EnrollmentService service) {
        this.service = service;
    }

    /**
     * Sin {@code includeClosed}, solo las vigentes. Con {@code includeClosed}
     * sin valor o con {@code true}, también las cerradas.
     */
    @GetMapping
    public List<GroupEnrollmentResponse> list(@PathVariable Integer groupId,
                                              @RequestParam MultiValueMap<String, String> params) {
        return service.listForGroup(groupId, IncludeClosedParam.read(params));
    }
}
