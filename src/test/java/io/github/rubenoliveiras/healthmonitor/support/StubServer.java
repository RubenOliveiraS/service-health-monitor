package io.github.rubenoliveiras.healthmonitor.support;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.concurrent.Executors;

/** A tiny local HTTP server for tests, so no test depends on the internet. */
public final class StubServer implements AutoCloseable {

    private final HttpServer server;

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

    /** Answers {@code path} with the given status after an optional delay. */
    public StubServer respond(String path, int status, Duration delay) {
        server.createContext(path, exchange -> {
            try {
                Thread.sleep(delay);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            byte[] body = "{}".getBytes();
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        return this;
    }

    public StubServer respond(String path, int status) {
        return respond(path, status, Duration.ZERO);
    }

    public String url(String path) {
        return "http://127.0.0.1:" + server.getAddress().getPort() + path;
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
