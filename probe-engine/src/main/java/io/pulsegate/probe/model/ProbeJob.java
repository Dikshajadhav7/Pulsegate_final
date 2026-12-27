package io.pulsegate.probe.model;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Application-side record of each endpoint's Quartz job. Quartz's own tables
 * are opaque blobs, so this table is what the API and dashboards query for
 * the next scheduled run.
 */
@Entity
@Table(name = "probe_jobs")
public class ProbeJob {

    @Id
    @Column(name = "job_id")
    private UUID jobId;

    @Column(name = "endpoint_id", nullable = false, unique = true)
    private Long endpointId;

    @Column(name = "next_run")
    private Instant nextRun;

    @Column(name = "cron_spec", nullable = false)
    private String cronSpec;

    protected ProbeJob() {
    }

    public ProbeJob(UUID jobId, long endpointId, String cronSpec, Instant nextRun) {
        this.jobId = jobId;
        this.endpointId = endpointId;
        this.cronSpec = cronSpec;
        this.nextRun = nextRun;
    }

    public void reschedule(String cronSpec, Instant nextRun) {
        this.cronSpec = cronSpec;
        this.nextRun = nextRun;
    }

    public void advanceTo(Instant nextRun) {
        this.nextRun = nextRun;
    }

    public UUID getJobId() {
        return jobId;
    }

    public Long getEndpointId() {
        return endpointId;
    }

    public Instant getNextRun() {
        return nextRun;
    }

    public String getCronSpec() {
        return cronSpec;
    }
}
