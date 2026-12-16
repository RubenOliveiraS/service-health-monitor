package io.github.rubenoliveiras.healthmonitor.domain;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IncidentRepository extends JpaRepository<Incident, Long> {

    Optional<Incident> findFirstByServiceAndResolvedAtIsNull(MonitoredService service);
}
