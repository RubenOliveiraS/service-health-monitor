package io.github.rubenoliveiras.healthmonitor.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.header.HeaderWriter;
import org.springframework.security.web.header.writers.ContentSecurityPolicyHeaderWriter;
import org.springframework.security.web.header.writers.DelegatingRequestMatcherHeaderWriter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.NegatedRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

/**
 * Who may call what.
 *
 * <ul>
 *   <li>Public: the status page, the read-only status endpoints, the health check and the API docs.</li>
 *   <li>Admin (HTTP Basic, role ADMIN): everything under /api/admin.</li>
 *   <li>Anything else: denied. New endpoints are closed until they are listed here.</li>
 * </ul>
 *
 * <p>CSRF protection is off because the API is stateless: no session and no cookies,
 * credentials travel in every request, so a malicious site cannot ride on a logged-in
 * browser session.
 *
 * <p>Pages get a strict Content Security Policy: scripts, styles and requests only from
 * this origin, so injected markup could not run code or send data elsewhere. Swagger UI
 * is left out because its page relies on inline code it does not control.
 */
@Configuration
public class SecurityConfig {

    private static final Logger log = LoggerFactory.getLogger(SecurityConfig.class);

    static final String CONTENT_SECURITY_POLICY = String.join("; ",
            "default-src 'self'",
            "script-src 'self'",
            "style-src 'self'",
            "img-src 'self' data:",
            "connect-src 'self'",
            "object-src 'none'",
            "base-uri 'self'",
            "form-action 'self'",
            "frame-ancestors 'none'");

    @Bean
    SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .headers(headers -> headers.addHeaderWriter(contentSecurityPolicy()))
                .authorizeHttpRequests(auth -> auth
                        // The status page built from web/ (index.html is also reached by a
                        // forward from "/", and forwards are authorized too).
                        .requestMatchers(HttpMethod.GET, "/", "/index.html", "/favicon.svg", "/assets/**")
                        .permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/status", "/api/services/*/uptime", "/api/incidents")
                        .permitAll()
                        .requestMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/v3/api-docs", "/v3/api-docs/**", "/swagger-ui.html",
                                "/swagger-ui/**").permitAll()
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        .requestMatchers("/error").permitAll()
                        .anyRequest().denyAll())
                .httpBasic(Customizer.withDefaults());
        return http.build();
    }

    private static HeaderWriter contentSecurityPolicy() {
        PathPatternRequestMatcher.Builder path = PathPatternRequestMatcher.withDefaults();
        RequestMatcher swaggerUi = new OrRequestMatcher(
                path.matcher("/swagger-ui.html"), path.matcher("/swagger-ui/**"));
        return new DelegatingRequestMatcherHeaderWriter(new NegatedRequestMatcher(swaggerUi),
                new ContentSecurityPolicyHeaderWriter(CONTENT_SECURITY_POLICY));
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        // Delegating encoder: bcrypt today, and stored hashes say which algorithm made them.
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    @Bean
    UserDetailsService users(AdminProperties admin, PasswordEncoder encoder) {
        if (!admin.configured()) {
            log.warn("No admin password set (monitor.admin.password): the admin endpoints are closed");
            return new InMemoryUserDetailsManager();
        }
        return new InMemoryUserDetailsManager(User.withUsername(admin.username())
                .password(encoder.encode(admin.password()))
                .roles("ADMIN")
                .build());
    }
}
