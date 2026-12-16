package io.github.rubenoliveiras.healthmonitor.alert;

import io.github.rubenoliveiras.healthmonitor.incident.IncidentOpened;
import io.github.rubenoliveiras.healthmonitor.incident.IncidentResolved;

/**
 * One way of telling people about incidents (log, email…). Adding a channel, such as
 * Slack or Telegram, means adding one more implementation; nothing else changes.
 */
public interface AlertSender {

    void incidentOpened(IncidentOpened incident);

    void incidentResolved(IncidentResolved incident);
}
