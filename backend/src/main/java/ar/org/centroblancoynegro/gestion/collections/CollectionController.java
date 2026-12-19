package ar.org.centroblancoynegro.gestion.collections;

import ar.org.centroblancoynegro.gestion.collections.CollectionDtos.GroupCollectionsResponse;
import ar.org.centroblancoynegro.gestion.collections.CollectionDtos.TeacherCollectionsResponse;
import ar.org.centroblancoynegro.gestion.collections.CollectionExportService.ExportedFile;
import ar.org.centroblancoynegro.gestion.disciplinegroups.DisciplineGroupController;
import ar.org.centroblancoynegro.gestion.teachers.TeacherController;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Lo cobrado en el mes en cada grupo (US-103), desde el profesor o desde el grupo.
 * Solo la secretaría y el administrador ({@code SecurityConfig}, por la dirección
 * de profesores y la de grupos).
 */
@RestController
public class CollectionController {

    private static final String OF_TEACHER = TeacherController.PATH + "/{id}/collections";
    private static final String OF_GROUP = DisciplineGroupController.PATH + "/{id}/collections";
    private static final MediaType XLSX =
            MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final CollectionService collections;
    private final CollectionExportService exports;

    public CollectionController(CollectionService collections, CollectionExportService exports) {
        this.collections = collections;
        this.exports = exports;
    }

    /** Sin {@code month} ({@code AAAA-MM}), el mes en curso; sin {@code groupIds}, todos los que da hoy. */
    @GetMapping(OF_TEACHER)
    public TeacherCollectionsResponse ofTeacher(@PathVariable Integer id,
                                                @RequestParam(required = false) String month,
                                                @RequestParam(required = false) List<Integer> groupIds) {
        return collections.ofTeacher(id, month, groupIds);
    }

    @GetMapping(OF_TEACHER + "/export")
    public ResponseEntity<byte[]> exportOfTeacher(@PathVariable Integer id,
                                                  @RequestParam(required = false) String month,
                                                  @RequestParam(required = false) List<Integer> groupIds) {
        return download(exports.ofTeacher(id, month, groupIds));
    }

    @GetMapping(OF_GROUP)
    public GroupCollectionsResponse ofGroup(@PathVariable Integer id,
                                            @RequestParam(required = false) String month) {
        return collections.ofGroup(id, month);
    }

    @GetMapping(OF_GROUP + "/export")
    public ResponseEntity<byte[]> exportOfGroup(@PathVariable Integer id,
                                                @RequestParam(required = false) String month) {
        return download(exports.ofGroup(id, month));
    }

    private static ResponseEntity<byte[]> download(ExportedFile file) {
        return ResponseEntity.ok()
                .contentType(XLSX)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(file.name()).build().toString())
                .body(file.content());
    }
}
