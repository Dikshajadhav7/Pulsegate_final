package io.pulsegate.alert.model;

/**
 * What a rule watches for. Each condition reads exactly one signal source,
 * so a rule's consecutive-breach count is never advanced by events that
 * cannot say anything about it.
 */
public enum AlertCondition {

    /** The probe classified the endpoint as DOWN for any reason, including timeouts. */
    DOWN(AlertSignal.Source.PROBE, false),

    /** Any 5xx response; named for the most common case. */
    HTTP_500(AlertSignal.Source.PROBE, false),

    HTTP_4XX(AlertSignal.Source.PROBE, false),

    /** Response slower than threshold milliseconds. A failed probe has no latency and does not count. */
    LATENCY(AlertSignal.Source.PROBE, true),

    /** A multi-step chain did not complete with every step UP. */
    CHAIN_FAILURE(AlertSignal.Source.CHAIN, false),

    /**
     * An SLA policy on the endpoint is burning its budget too fast. With a
     * threshold of 0 the policy's own multi-window verdict decides; a
     * positive threshold fires on that burn rate or above instead.
     */
    BURN_RATE(AlertSignal.Source.BURN_RATE, false);

    private final AlertSignal.Source source;
    private final boolean thresholdRequired;

    AlertCondition(AlertSignal.Source source, boolean thresholdRequired) {
        this.source = source;
        this.thresholdRequired = thresholdRequired;
    }

    public AlertSignal.Source source() {
        return source;
    }

    public boolean thresholdRequired() {
        return thresholdRequired;
    }
}
