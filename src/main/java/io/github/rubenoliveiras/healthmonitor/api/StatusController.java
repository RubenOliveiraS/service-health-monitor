package io.github.rubenoliveiras.healthmonitor.api;

import io.github.rubenoliveiras.healthmonitor.api.ApiModels.IncidentView;
import io.github.rubenoliveiras.healthmonitor.api.ApiModels.PageResponse;
import io.github.rubenoliveiras.healthmonitor.api.ApiModels.StatusResponse;
import io.github.rubenoliveiras.healthmonitor.api.ApiModels.UptimeResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Public, read-only endpoints for the status page. */
@RestController
@RequestMapping("/api")
@Tag(name = "Status", description = "Public status of the monitored services")
public class StatusController {

    private final StatusQueryService queries;

    public StatusController(StatusQueryService queries) {
        this.queries = queries;
    }

    @GetMapping("/status")
    @Operation(summary = "Current state of every monitored service, with 24 h and 90 day uptime")
    public StatusResponse status() {
        return queries.status();
    }

    @GetMapping("/services/{name}/uptime")
    @Operation(summary = "Uptime per day of one service (UTC days, today included)")
    public UptimeResponse uptime(@PathVariable String name,
                                 @RequestParam(defaultValue = "90") @Min(1) @Max(90) int days) {
        return queries.uptime(name, days);
    }

    @GetMapping("/incidents")
    @Operation(summary = "Incidents, newest first, optionally for one service")
    public PageResponse<IncidentView> incidents(@RequestParam(required = false) String service,
                                                @RequestParam(defaultValue = "0") @Min(0) int page,
                                                @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return queries.incidents(service, page, size);
    }
}
