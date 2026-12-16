package io.github.rubenoliveiras.healthmonitor.check;

import io.github.rubenoliveiras.healthmonitor.domain.CheckResultRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deletes old check results. At one check per minute, each service adds about
 * 1,440 rows a day, so without this the table grows without limit.
 */
@Component
public class RetentionJob {

    private static final Logger log = LoggerFactory.getLogger(RetentionJob.class);

    private final CheckResultRepository results;
    private final Clock clock;
    private final Duration retention;

    public RetentionJob(CheckResultRepository results, Clock clock,
                        @Value("${monitor.retention:P90D}") Duration retention) {
        this.results = results;
        this.clock = clock;
        this.retention = retention;
    }

    @Scheduled(cron = "${monitor.retention-cron:0 30 3 * * *}", zone = "UTC")
    @Transactional
    public int deleteExpired() {
        Instant cutoff = clock.instant().minus(retention);
        int deleted = results.deleteOlderThan(cutoff);
        if (deleted > 0) {
            log.info("Deleted {} check results older than {}", deleted, cutoff);
        }
        return deleted;
    }
}
