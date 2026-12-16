package io.github.rubenoliveiras.healthmonitor.api;

import io.github.rubenoliveiras.healthmonitor.api.ApiModels.AdminServiceView;
import io.github.rubenoliveiras.healthmonitor.api.ApiModels.CheckView;
import io.github.rubenoliveiras.healthmonitor.check.CheckRunner;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Endpoints for the operator. Protected by HTTP Basic (see SecurityConfig). */
@RestController
@RequestMapping("/api/admin")
@Tag(name = "Admin", description = "Full details and manual runs (authentication required)")
@SecurityRequirement(name = "admin")
public class AdminController {

    private final StatusQueryService queries;
    private final CheckRunner runner;

    public AdminController(StatusQueryService queries, CheckRunner runner) {
        this.queries = queries;
        this.runner = runner;
    }

    @GetMapping("/services")
    @Operation(summary = "Every service, including disabled ones, with its URL and last error")
    public List<AdminServiceView> services() {
        return queries.adminServices();
    }

    @PostMapping("/checks")
    @Operation(summary = "Check every enabled service now (409 if a run is already in progress)")
    public List<CheckView> runChecks() {
        return runner.runNowIfIdle()
                .orElseThrow(CheckRunInProgressException::new)
                .stream()
                .map(r -> new CheckView(r.getService().getName(), r.isUp(), r.getHttpStatus(),
                        r.getResponseTimeMs(), r.getError()))
                .toList();
    }
}
