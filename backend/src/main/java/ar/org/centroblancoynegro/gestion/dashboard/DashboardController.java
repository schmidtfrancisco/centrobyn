package ar.org.centroblancoynegro.gestion.dashboard;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/dashboard")
public class DashboardController {

    private final DashboardRepository dashboard;
    private final Clock clock;

    public DashboardController(DashboardRepository dashboard, Clock clock) {
        this.dashboard = dashboard;
        this.clock = clock;
    }

    @GetMapping
    public DashboardResponse get() {
        return dashboard.summary(LocalDate.now(clock));
    }

    public record DashboardResponse(long activeMembers, long newMembersThisMonth, long chargesDueSoon,
                                    List<MonthlyCount> activeMembersByMonth) {}

    public record MonthlyCount(String month, long count) {}
}
