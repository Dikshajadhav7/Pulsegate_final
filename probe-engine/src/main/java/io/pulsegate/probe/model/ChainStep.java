package io.pulsegate.probe.model;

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
@Table(name = "chain_steps")
public class ChainStep {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "endpoint_id", nullable = false, updatable = false)
    private Long endpointId;

    @Column(name = "step_order", nullable = false)
    private int stepOrder;

    @Column(nullable = false)
    private String url;

    @Column(nullable = false, length = 10)
    private String method;

    private String extractor;

    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, String> headers;

    @Column(name = "expected_status", nullable = false)
    private int expectedStatus;

    protected ChainStep() {
    }

    public ChainStep(long endpointId, int stepOrder, String url, String method, String extractor,
                     Map<String, String> headers, int expectedStatus) {
        this.endpointId = endpointId;
        this.stepOrder = stepOrder;
        this.url = url;
        this.method = method;
        this.extractor = extractor;
        this.headers = headers == null || headers.isEmpty() ? null : new LinkedHashMap<>(headers);
        this.expectedStatus = expectedStatus;
    }

    public Long getId() {
        return id;
    }

    public Long getEndpointId() {
        return endpointId;
    }

    public int getStepOrder() {
        return stepOrder;
    }

    public String getUrl() {
        return url;
    }

    public String getMethod() {
        return method;
    }

    public String getExtractor() {
        return extractor;
    }

    public Map<String, String> getHeaders() {
        return headers == null ? Map.of() : Map.copyOf(headers);
    }

    public int getExpectedStatus() {
        return expectedStatus;
    }
}
