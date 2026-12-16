package io.github.rubenoliveiras.healthmonitor.alert;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class AlertTextTest {

    @Test
    void durationsAreShortAndReadable() {
        assertThat(AlertText.duration(Duration.ofSeconds(45))).isEqualTo("45 s");
        assertThat(AlertText.duration(Duration.ofSeconds(754))).isEqualTo("12 min");
        assertThat(AlertText.duration(Duration.ofMinutes(185))).isEqualTo("3 h 5 min");
        assertThat(AlertText.duration(Duration.ofHours(52))).isEqualTo("2 d 4 h");
        assertThat(AlertText.duration(Duration.ofSeconds(-3))).isEqualTo("0 s");
    }
}
