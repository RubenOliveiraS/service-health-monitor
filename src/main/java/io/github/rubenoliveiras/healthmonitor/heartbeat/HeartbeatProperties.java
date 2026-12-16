package io.github.rubenoliveiras.healthmonitor.heartbeat;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param url ping URL of a "dead man's switch" service such as healthchecks.io
 *            ({@code https://hc-ping.com/<uuid>}). Empty means off.
 */
@ConfigurationProperties(prefix = "monitor.heartbeat")
public record HeartbeatProperties(URI url, @DefaultValue("PT10S") Duration timeout) {
}
