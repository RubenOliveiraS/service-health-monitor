package io.github.rubenoliveiras.healthmonitor.domain;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MonitoredServiceRepository extends JpaRepository<MonitoredService, Long> {

    Optional<MonitoredService> findByName(String name);

    List<MonitoredService> findByEnabledTrueOrderByNameAsc();

    List<MonitoredService> findAllByOrderByNameAsc();
}
