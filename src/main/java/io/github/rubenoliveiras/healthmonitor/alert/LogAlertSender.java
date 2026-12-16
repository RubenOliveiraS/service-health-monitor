package io.github.rubenoliveiras.healthmonitor.alert;

import io.github.rubenoliveiras.healthmonitor.incident.IncidentOpened;
import io.github.rubenoliveiras.healthmonitor.incident.IncidentResolved;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Always on: every incident is written to the log, whatever other channel is configured. */
@Component
public class LogAlertSender implements AlertSender {

    private static final Logger log = LoggerFactory.getLogger(LogAlertSender.class);

    @Override
    public void incidentOpened(IncidentOpened incident) {
        log.warn("ALERT {} is DOWN since {}: {}", incident.serviceName(), incident.startedAt(), incident.cause());
    }

    @Override
    public void incidentResolved(IncidentResolved incident) {
        log.info("ALERT {} RECOVERED after {}", incident.serviceName(), AlertText.duration(incident.downtime()));
    }
}
