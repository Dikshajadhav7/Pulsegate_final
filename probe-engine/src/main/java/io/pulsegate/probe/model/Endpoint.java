package io.pulsegate.probe.model;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "endpoints")
public class Endpoint {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "workspace_id", nullable = false, updatable = false)
    private Long workspaceId;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String url;

    @Column(nullable = false, length = 10)
    private String method;

    @Column(name = "frequency_minutes", nullable = false)
    private int frequencyMinutes;

    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, String> headers;

    @Column(name = "expected_status", nullable = false)
    private int expectedStatus;

    private String extractor;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Endpoint() {
    }

    public Endpoint(long workspaceId, EndpointSpec spec, Instant createdAt) {
        this.workspaceId = workspaceId;
        this.createdAt = createdAt;
        apply(spec);
    }

    public final void apply(EndpointSpec spec) {
        this.name = spec.name();
        this.url = spec.url();
        this.method = spec.method();
        this.frequencyMinutes = spec.frequencyMinutes();
        this.headers = spec.headers() == null ? null : new LinkedHashMap<>(spec.headers());
        this.expectedStatus = spec.expectedStatus();
        this.extractor = spec.extractor();
    }

    public Long getId() {
        return id;
    }

    public Long getWorkspaceId() {
        return workspaceId;
    }

    public String getName() {
        return name;
    }

    public String getUrl() {
        return url;
    }

    public String getMethod() {
        return method;
    }

    public int getFrequencyMinutes() {
        return frequencyMinutes;
    }

    public Map<String, String> getHeaders() {
        return headers == null ? Map.of() : Map.copyOf(headers);
    }

    public int getExpectedStatus() {
        return expectedStatus;
    }

    public String getExtractor() {
        return extractor;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    /** The mutable subset of an endpoint, shared by create and full update. */
    public record EndpointSpec(
            String name,
            String url,
            String method,
            int frequencyMinutes,
            Map<String, String> headers,
            int expectedStatus,
            String extractor) {
    }
}
