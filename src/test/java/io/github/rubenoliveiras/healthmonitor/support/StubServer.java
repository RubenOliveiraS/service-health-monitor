package io.github.rubenoliveiras.healthmonitor.support;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.function.IntSupplier;

/**
 * A tiny local HTTP server for tests, so no test depends on the internet. It can
 * answer a fixed or changing status code, and it records the requests it receives.
 */
public final class StubServer implements AutoCloseable {

    /** One request as the stub received it. Header names are lower-case. */
    public record RecordedRequest(String method, String path, Map<String, String> headers, String body) {
    }

    private final HttpServer server;
    private final List<RecordedRequest> requests = new CopyOnWriteArrayList<>();

    private StubServer(HttpServer server) {
        this.server = server;
    }

    public static StubServer start() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
            server.start();
            return new StubServer(server);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Answers {@code path} with whatever status the supplier gives at that moment. */
    public StubServer respond(String path, IntSupplier status, Duration delay) {
        server.createContext(path, exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            Map<String, String> headers = new java.util.HashMap<>();
            exchange.getRequestHeaders().forEach((name, values) -> headers.put(name.toLowerCase(), values.getFirst()));
            requests.add(new RecordedRequest(exchange.getRequestMethod(), exchange.getRequestURI().getPath(),
                    headers, body));
            try {
                Thread.sleep(delay);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            byte[] response = "{}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status.getAsInt(), response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        return this;
    }

    public StubServer respond(String path, int status, Duration delay) {
        return respond(path, () -> status, delay);
    }

    public StubServer respond(String path, int status) {
        return respond(path, () -> status, Duration.ZERO);
    }

    public StubServer respond(String path, IntSupplier status) {
        return respond(path, status, Duration.ZERO);
    }

    public List<RecordedRequest> requests() {
        return List.copyOf(requests);
    }

    public void clearRequests() {
        requests.clear();
    }

    public String url(String path) {
        return "http://127.0.0.1:" + server.getAddress().getPort() + path;
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
