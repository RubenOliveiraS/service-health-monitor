package io.github.rubenoliveiras.healthmonitor.domain;

import java.time.LocalDate;

/** One day of results of one service (UTC days). Read through an interface projection. */
public interface DailyCount {

    LocalDate getDay();

    long getChecks();

    long getUpChecks();
}
