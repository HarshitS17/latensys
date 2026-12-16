package com.harshit.monitoring.controller;

import com.harshit.monitoring.config.RateLimitConfig;
import com.harshit.monitoring.service.MonitoringService;
import com.harshit.monitoring.service.PolicyService;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
public class RateLimitController {

    private final MonitoringService monitoringService;

    private final RateLimitConfig rateLimitConfig;
    private final PolicyService policies;

    public RateLimitController(MonitoringService monitoringService, RateLimitConfig rateLimitConfig, PolicyService policies) {
        this.monitoringService = monitoringService;
        this.rateLimitConfig = rateLimitConfig;
        this.policies = policies;
    }

    @GetMapping("/monitor/rate-limit")
    public Map<String, Object> getRateLimitStats() {

        MonitoringService.Accounting counts = monitoringService.getAccounting();

        return Map.of(
                "enabled", true,
                "limit", rateLimitConfig.getDefaultMaxRequests(),
                "windowSeconds", rateLimitConfig.getDefaultWindowSeconds(),
                "overrides", combinedOverrides(),
                "blockedRequests", counts.blocked(),
                "attemptedRequests", counts.attempted(),
                "blockPercentage", counts.blockedPercentage()
        );
    }

    private Map<String, Object> combinedOverrides() {
        Map<String, Object> values = new java.util.LinkedHashMap<>(rateLimitConfig.getOverrides());
        values.putAll(policies.overrides());
        return values;
    }
}
