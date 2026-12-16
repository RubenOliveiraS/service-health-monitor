package io.github.rubenoliveiras.healthmonitor.alert;

import io.github.rubenoliveiras.healthmonitor.incident.IncidentOpened;
import io.github.rubenoliveiras.healthmonitor.incident.IncidentResolved;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Hands incident events to every alert channel, only once the transaction that
 * opened or closed the incident has been committed.
 */
@Component
public class AlertDispatcher {

    private static final Logger log = LoggerFactory.getLogger(AlertDispatcher.class);

    private final List<AlertSender> senders;

    public AlertDispatcher(List<AlertSender> senders) {
        this.senders = senders;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(IncidentOpened incident) {
        for (AlertSender sender : senders) {
            safely(sender, () -> sender.incidentOpened(incident));
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(IncidentResolved incident) {
        for (AlertSender sender : senders) {
            safely(sender, () -> sender.incidentResolved(incident));
        }
    }

    /** One broken channel must not stop the others. */
    private static void safely(AlertSender sender, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException e) {
            log.error("Alert channel {} failed", sender.getClass().getSimpleName(), e);
        }
    }
}
