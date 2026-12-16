package io.github.rubenoliveiras.healthmonitor.domain;

import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IncidentRepository extends JpaRepository<Incident, Long> {

    Optional<Incident> findFirstByServiceAndResolvedAtIsNull(MonitoredService service);

    // @EntityGraph loads each incident's service in the same query. Without it, listing
    // 20 incidents would run 1 query for the page plus up to 20 more for the services (N+1).
    @EntityGraph(attributePaths = "service")
    List<Incident> findByResolvedAtIsNull();

    @EntityGraph(attributePaths = "service")
    Page<Incident> findAllByOrderByStartedAtDesc(Pageable pageable);

    @EntityGraph(attributePaths = "service")
    Page<Incident> findByServiceOrderByStartedAtDesc(MonitoredService service, Pageable pageable);
}
