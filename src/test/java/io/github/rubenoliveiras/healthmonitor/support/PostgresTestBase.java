package io.github.rubenoliveiras.healthmonitor.support;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Integration tests run against a real PostgreSQL, never an in-memory substitute,
 * so the Flyway migrations and the SQL are exercised exactly as in production.
 *
 * <p>By default a throwaway container is started with Testcontainers (needs Docker).
 * Where Docker is not available, point TEST_DATABASE_URL (plus TEST_DATABASE_USER and
 * TEST_DATABASE_PASSWORD) at an empty database instead.
 */
public abstract class PostgresTestBase {

    private static final String EXTERNAL_URL = System.getenv("TEST_DATABASE_URL");
    private static final PostgreSQLContainer CONTAINER =
            EXTERNAL_URL == null ? new PostgreSQLContainer("postgres:16-alpine") : null;

    static {
        if (CONTAINER != null) {
            CONTAINER.start(); // shared by all test classes; stopped by Testcontainers on JVM exit
        }
    }

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        if (CONTAINER != null) {
            registry.add("spring.datasource.url", CONTAINER::getJdbcUrl);
            registry.add("spring.datasource.username", CONTAINER::getUsername);
            registry.add("spring.datasource.password", CONTAINER::getPassword);
        } else {
            registry.add("spring.datasource.url", () -> EXTERNAL_URL);
            registry.add("spring.datasource.username", () -> envOr("TEST_DATABASE_USER", "postgres"));
            registry.add("spring.datasource.password", () -> envOr("TEST_DATABASE_PASSWORD", ""));
        }
    }

    private static String envOr(String name, String fallback) {
        String value = System.getenv(name);
        return value != null ? value : fallback;
    }
}
