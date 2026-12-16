package io.github.rubenoliveiras.healthmonitor.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface CheckResultRepository extends JpaRepository<CheckResult, Long> {

    Optional<CheckResult> findFirstByServiceOrderByCheckedAtDesc(MonitoredService service);

    List<CheckResult> findByServiceAndCheckedAtGreaterThanEqualOrderByCheckedAtAsc(
            MonitoredService service, Instant from);

    /** Bulk delete for the retention job; avoids loading old rows into memory. */
    @Modifying
    @Query("delete from CheckResult r where r.checkedAt < :before")
    int deleteOlderThan(Instant before);
}
