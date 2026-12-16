package io.github.rubenoliveiras.healthmonitor.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface CheckResultRepository extends JpaRepository<CheckResult, Long> {

    Optional<CheckResult> findFirstByServiceOrderByCheckedAtDesc(MonitoredService service);

    /** The most recent results of a service, newest first. */
    List<CheckResult> findByServiceOrderByCheckedAtDesc(MonitoredService service, Limit limit);

    List<CheckResult> findByServiceAndCheckedAtGreaterThanEqualOrderByCheckedAtAsc(
            MonitoredService service, Instant from);

    /** Checks and successful checks per service since a moment, in one grouped query. */
    @Query("""
            select new io.github.rubenoliveiras.healthmonitor.domain.UptimeCount(
                r.service.id, count(r), sum(case when r.up = true then 1L else 0L end))
            from CheckResult r
            where r.checkedAt >= :from
            group by r.service.id
            """)
    List<UptimeCount> countPerServiceSince(Instant from);

    /**
     * Results of one service grouped by UTC day. Native SQL because date_trunc and
     * FILTER are PostgreSQL features with no portable JPQL equivalent.
     */
    @Query(value = """
            select cast(date_trunc('day', checked_at at time zone 'UTC') as date) as "day",
                   count(*) as "checks",
                   count(*) filter (where up) as "upChecks"
            from check_result
            where service_id = :serviceId and checked_at >= :from
            group by 1
            order by 1
            """, nativeQuery = true)
    List<DailyCount> countPerDay(long serviceId, Instant from);

    /** Bulk delete for the retention job; avoids loading old rows into memory. */
    @Modifying
    @Query("delete from CheckResult r where r.checkedAt < :before")
    int deleteOlderThan(Instant before);
}
