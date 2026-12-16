package io.github.rubenoliveiras.healthmonitor.check;

import java.io.IOException;
import java.net.ConnectException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import org.springframework.stereotype.Component;

/**
 * Sends one GET request and decides whether the service is up.
 *
 * <p>"Up" means the exact expected status code arrived within the timeout. Redirects
 * are not followed: a health endpoint that suddenly redirects (for example to a login
 * page) is a change worth noticing, not a success.
 */
@Component
public class HttpHealthProbe {

    static final String USER_AGENT = "service-health-monitor/0.1";
    private static final int MAX_ERROR_LENGTH = 500;

    private final HttpClient client;

    public HttpHealthProbe() {
        this(HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NEVER)
                .connectTimeout(Duration.ofSeconds(10))
                .build());
    }

    HttpHealthProbe(HttpClient client) {
        this.client = client;
    }

    public ProbeOutcome probe(String url, int expectedStatus, Duration timeout) {
        long start = System.nanoTime();
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(timeout)
                    .header("User-Agent", USER_AGENT)
                    .GET()
                    .build();
            // The body is not needed and could be large: discard it.
            HttpResponse<Void> response = client.send(request, HttpResponse.BodyHandlers.discarding());
            long elapsed = elapsedMs(start);
            int status = response.statusCode();
            if (status == expectedStatus) {
                return new ProbeOutcome(true, status, elapsed, null);
            }
            return new ProbeOutcome(false, status, elapsed,
                    "Expected HTTP " + expectedStatus + " but got " + status);
        } catch (HttpConnectTimeoutException e) {
            return down(start, "Connection timed out");
        } catch (HttpTimeoutException e) {
            return down(start, "No response within " + timeout.toMillis() + " ms");
        } catch (ConnectException e) {
            return down(start, "Connection refused");
        } catch (IOException e) {
            return down(start, describe(e));
        } catch (IllegalArgumentException e) {
            // Malformed URL in configuration: report it instead of crashing the whole run.
            return down(start, "Invalid URL: " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return down(start, "Check interrupted");
        }
    }

    private static ProbeOutcome down(long start, String reason) {
        return new ProbeOutcome(false, null, elapsedMs(start), truncate(reason));
    }

    private static String describe(IOException e) {
        String message = e.getMessage();
        String type = e.getClass().getSimpleName();
        return message == null || message.isBlank() ? type : type + ": " + message;
    }

    private static String truncate(String text) {
        return text.length() <= MAX_ERROR_LENGTH ? text : text.substring(0, MAX_ERROR_LENGTH);
    }

    private static long elapsedMs(long startNanos) {
        return Duration.ofNanos(System.nanoTime() - startNanos).toMillis();
    }
}
