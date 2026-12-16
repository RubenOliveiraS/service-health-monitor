package io.github.rubenoliveiras.healthmonitor.alert;

import io.github.rubenoliveiras.healthmonitor.incident.IncidentOpened;
import io.github.rubenoliveiras.healthmonitor.incident.IncidentResolved;
import java.time.Duration;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/** Builds the subject and body of alert messages, so every channel says the same thing. */
final class AlertText {

    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss 'UTC'").withZone(ZoneOffset.UTC);

    private AlertText() {
    }

    static String subject(IncidentOpened incident) {
        return "[DOWN] " + incident.serviceName();
    }

    static String subject(IncidentResolved incident) {
        return "[RECOVERED] " + incident.serviceName() + " after " + duration(incident.downtime());
    }

    static String body(IncidentOpened incident) {
        return """
                %s is not responding as expected.

                URL:    %s
                Since:  %s
                Reason: %s

                You will get another message when it recovers.
                """.formatted(incident.serviceName(), incident.url(), TIME.format(incident.startedAt()),
                incident.cause() == null ? "unknown" : incident.cause());
    }

    static String body(IncidentResolved incident) {
        return """
                %s is responding again.

                URL:      %s
                Down:     %s → %s
                Downtime: %s
                Reason:   %s
                """.formatted(incident.serviceName(), incident.url(), TIME.format(incident.startedAt()),
                TIME.format(incident.resolvedAt()), duration(incident.downtime()),
                incident.cause() == null ? "unknown" : incident.cause());
    }

    /** "45 s", "12 min", "3 h 5 min", "2 d 4 h". */
    static String duration(Duration duration) {
        long seconds = Math.max(0, duration.toSeconds());
        if (seconds < 60) {
            return seconds + " s";
        }
        long minutes = seconds / 60;
        if (minutes < 60) {
            return minutes + " min";
        }
        long hours = minutes / 60;
        if (hours < 24) {
            return hours + " h " + (minutes % 60) + " min";
        }
        return (hours / 24) + " d " + (hours % 24) + " h";
    }
}
