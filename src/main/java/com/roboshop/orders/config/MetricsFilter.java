package com.roboshop.orders.config;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tags;
import io.micrometer.core.instrument.Timer;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;

import java.io.IOException;
import java.time.Duration;

/** Records http_requests_total and http_request_duration_seconds. */
@Component
public class MetricsFilter extends OncePerRequestFilter {

    private static final Duration[] BUCKETS = {
            Duration.ofMillis(5), Duration.ofMillis(10), Duration.ofMillis(25), Duration.ofMillis(50),
            Duration.ofMillis(100), Duration.ofMillis(250), Duration.ofMillis(500), Duration.ofSeconds(1),
            Duration.ofMillis(2500), Duration.ofSeconds(5), Duration.ofSeconds(10)
    };

    private final MeterRegistry registry;

    public MetricsFilter(MeterRegistry registry) {
        this.registry = registry;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        long start = System.nanoTime();
        int status = 500; // Kept when the handler throws.
        try {
            chain.doFilter(request, response);
            status = response.getStatus();
        } finally {
            record(request, status, Duration.ofNanos(System.nanoTime() - start));
        }
    }

    private void record(HttpServletRequest request, int status, Duration elapsed) {
        // The route template (/things/{id}), so ids never become label values.
        Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        // Spring's static file handler, "/**", picks up every path no controller matches.
        String route = pattern == null || pattern.equals("/**") ? "unmatched" : pattern.toString();
        if (route.equals("/health") || route.equals("/metrics")) {
            return;
        }

        Tags tags = Tags.of("method", request.getMethod(), "route", route, "status", String.valueOf(status));
        registry.counter("http.requests", tags).increment();
        Timer.builder("http.request.duration")
                .description("HTTP request latency in seconds.")
                .serviceLevelObjectives(BUCKETS)
                .tags(tags)
                .register(registry)
                .record(elapsed);
    }
}
