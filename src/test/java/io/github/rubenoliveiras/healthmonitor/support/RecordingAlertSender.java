package io.github.rubenoliveiras.healthmonitor.support;

import io.github.rubenoliveiras.healthmonitor.alert.AlertSender;
import io.github.rubenoliveiras.healthmonitor.incident.IncidentOpened;
import io.github.rubenoliveiras.healthmonitor.incident.IncidentResolved;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** An alert channel for tests that remembers what it was asked to send. */
public class RecordingAlertSender implements AlertSender {

    private final List<Object> received = new CopyOnWriteArrayList<>();

    @Override
    public void incidentOpened(IncidentOpened incident) {
        received.add(incident);
    }

    @Override
    public void incidentResolved(IncidentResolved incident) {
        received.add(incident);
    }

    public List<Object> received() {
        return List.copyOf(received);
    }

    public void clear() {
        received.clear();
    }
}
