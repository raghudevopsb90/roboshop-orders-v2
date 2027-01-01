package com.roboshop.orders;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

// MongoDB and RabbitMQ are not running: nothing listens on port 1, and the listener stays off.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.data.mongodb.uri=mongodb://127.0.0.1:1/orders?serverSelectionTimeoutMS=200",
        "spring.rabbitmq.listener.simple.auto-startup=false"
})
@AutoConfigureObservability(tracing = false)
class MetricsTest {

    @LocalServerPort
    private int port;

    // Not injected: Spring's own client would record its calls in the registry under test.
    private final TestRestTemplate http = new TestRestTemplate();

    private String url(String path) {
        return "http://localhost:" + port + path;
    }

    private String scrape() {
        ResponseEntity<String> response = http.getForEntity(url("/metrics"), String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return response.getBody();
    }

    private HttpStatus get(String path) {
        return HttpStatus.valueOf(http.getForEntity(url(path), String.class).getStatusCode().value());
    }

    @Test
    void servesJvmMetrics() {
        assertThat(scrape()).contains("jvm_memory_used_bytes{");
    }

    @Test
    void countsAndTimesCrashedRequestsByRouteTemplate() {
        assertThat(get("/orders/user/user-42")).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);

        String labels = "{method=\"GET\",route=\"/orders/user/{userId}\",status=\"500\",}";
        assertThat(scrape())
                .contains("http_requests_total" + labels + " 1.0")
                .contains("http_request_duration_seconds_count" + labels + " 1.0")
                .contains("http_request_duration_seconds_bucket{method=\"GET\",route=\"/orders/user/{userId}\",status=\"500\",le=\"10.0\",} 1.0")
                .doesNotContain("user-42");
    }

    @Test
    void unknownPathsShareOneRouteLabel() {
        assertThat(get("/no-such-path")).isEqualTo(HttpStatus.NOT_FOUND);

        assertThat(scrape())
                .contains("http_requests_total{method=\"GET\",route=\"unmatched\",status=\"404\",} 1.0")
                .doesNotContain("no-such-path");
    }

    @Test
    void healthAndScrapesAreNotCounted() {
        assertThat(http.getForObject(url("/health"), String.class)).contains("\"service\":\"orders\"");
        scrape();

        assertThat(scrape())
                .doesNotContain("route=\"/health\"")
                .doesNotContain("route=\"/metrics\"")
                .doesNotContain("http_server_requests");
    }
}
