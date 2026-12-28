package io.pulsegate.alert.kafka;

public final class Topics {

    public static final String PROBE_RESULTS = "probe.results";
    public static final String CHAIN_RESULTS = "chain.results";
    public static final String SLA_BURN_RATE = "sla.burnrate";
    public static final String ALERT_FIRED = "alert.fired";
    public static final String ALERT_RESOLVED = "alert.resolved";
    public static final String NOTIFICATION_DELIVERY_FAILED = "notification.delivery_failed";

    private Topics() {
    }
}
