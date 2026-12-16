package io.github.rubenoliveiras.healthmonitor.heartbeat;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Who watches the watchman? After every complete run, this pings an external
 * service. If the pings stop (the monitor crashed, its database is down, the host is
 * gone), that external service sends the alert this monitor can no longer send.
 */
@Component
public class HeartbeatPinger {

    private static final Logger log = LoggerFactory.getLogger(HeartbeatPinger.class);

    private final HeartbeatProperties properties;
    private final HttpClient client;

    public HeartbeatPinger(HeartbeatProperties properties) {
        this.properties = properties;
        this.client = HttpClient.newBuilder().connectTimeout(properties.timeout()).build();
    }

    /** Returns whether the ping was delivered; never throws. */
    public boolean ping() {
        if (properties.url() == null) {
            return false;
        }
        try {
            HttpRequest request = HttpRequest.newBuilder(properties.url())
                    .timeout(properties.timeout())
                    .GET()
                    .build();
            int status = client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
            if (status / 100 != 2) {
                log.warn("Heartbeat ping answered HTTP {}", status);
                return false;
            }
            return true;
        } catch (IOException e) {
            log.warn("Heartbeat ping failed: {}", e.getMessage());
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
