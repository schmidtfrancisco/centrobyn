package ar.org.centroblancoynegro.gestion.dashboard;

import ar.org.centroblancoynegro.gestion.dashboard.DashboardController.DashboardResponse;
import ar.org.centroblancoynegro.gestion.dashboard.DashboardController.MonthlyCount;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

@Repository
public class DashboardRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public DashboardRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public DashboardResponse summary(LocalDate today) {
        YearMonth currentMonth = YearMonth.from(today);
        List<LocalDate> cutoffs = IntStream.rangeClosed(0, 5)
                .mapToObj(index -> currentMonth.minusMonths(5 - index).atEndOfMonth())
                .map(end -> end.isAfter(today) ? today : end)
                .toList();

        return jdbc.query("""
                SELECT cutoff, count(m.id) AS active_members,
                       (SELECT count(*) FROM members WHERE joined_on BETWEEN :monthStart AND :today) AS new_members,
                       (SELECT count(*)
                        FROM charges c
                        JOIN billing_periods bp ON bp.id = c.billing_period_id
                        WHERE c.status = 'PENDING'
                          AND COALESCE(c.due_date, bp.due_date) BETWEEN :today AND :dueThrough) AS charges_due_soon
                FROM unnest(CAST(ARRAY[:cutoffs] AS date[])) AS months(cutoff)
                LEFT JOIN members m ON m.joined_on <= cutoff AND (m.left_on IS NULL OR m.left_on > cutoff)
                GROUP BY cutoff
                ORDER BY cutoff
                """, Map.of("cutoffs", cutoffs, "monthStart", currentMonth.atDay(1),
                "today", today, "dueThrough", today.plusDays(10)), rs -> {
            rs.next();
            long newMembers = rs.getLong("new_members");
            long chargesDueSoon = rs.getLong("charges_due_soon");
            List<MonthlyCount> months = new ArrayList<>();
            do {
                YearMonth month = YearMonth.from(rs.getObject("cutoff", LocalDate.class));
                months.add(new MonthlyCount(month.toString(), rs.getLong("active_members")));
            } while (rs.next());
            return new DashboardResponse(months.getLast().count(), newMembers, chargesDueSoon, months);
        });
    }
}
