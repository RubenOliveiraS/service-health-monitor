package io.github.rubenoliveiras.healthmonitor.web;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.rubenoliveiras.healthmonitor.support.PostgresTestBase;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;

/**
 * The status page through a real server, not MockMvc: "/" reaches index.html through a
 * forward, and only a servlet container runs the forward (and its security check).
 * The page itself is a fixture in src/test/resources/static.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = "monitor.scheduling.enabled=false")
class StatusPageIntegrationTest extends PostgresTestBase {

    private static final HttpClient CLIENT = HttpClient.newHttpClient();

    @LocalServerPort
    private int port;

    @Test
    void pageIsPublicWithAStrictContentSecurityPolicy() throws Exception {
        HttpResponse<String> page = get("/");

        assertThat(page.statusCode()).isEqualTo(200);
        assertThat(page.body()).contains("Status page fixture");
        assertThat(page.headers().firstValue("Content-Security-Policy"))
                .hasValue("default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data:; "
                        + "connect-src 'self'; object-src 'none'; base-uri 'self'; form-action 'self'; "
                        + "frame-ancestors 'none'");
        // Not cached, so a new release shows up at once.
        assertThat(page.headers().firstValue("Cache-Control"))
                .hasValueSatisfying(value -> assertThat(value).contains("no-cache"));
        assertThat(page.headers().firstValue("X-Content-Type-Options")).hasValue("nosniff");
    }

    @Test
    void hashedAssetsAreCachedForAYear() throws Exception {
        HttpResponse<String> asset = get("/assets/fixture-1a2b3c.js");

        assertThat(asset.statusCode()).isEqualTo(200);
        assertThat(asset.headers().firstValue("Cache-Control")).hasValue("max-age=31536000, public, immutable");
    }

    @Test
    void swaggerUiIsLeftOutOfThePolicy() throws Exception {
        HttpResponse<String> swagger = get("/swagger-ui/index.html");

        assertThat(swagger.statusCode()).isEqualTo(200);
        assertThat(swagger.headers().firstValue("Content-Security-Policy")).isEmpty();
    }

    @Test
    void thePageIsReadOnly() throws Exception {
        HttpRequest post = HttpRequest.newBuilder(uri("/")).POST(HttpRequest.BodyPublishers.noBody()).build();

        assertThat(CLIENT.send(post, HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(401);
    }

    private HttpResponse<String> get(String path) throws IOException, InterruptedException {
        return CLIENT.send(HttpRequest.newBuilder(uri(path)).GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }
}
