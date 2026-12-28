package io.pulsegate.alert.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;

import io.pulsegate.alert.model.Incident;
import io.pulsegate.alert.model.Severity;
import org.junit.jupiter.api.Test;

class AlertEmailComposerTest {

    private static final Instant STARTED = Instant.parse("2026-03-01T10:36:00Z");

    @Test
    void firedEmailCarriesTheEssentialsAndALink() {
        AlertEmailComposer.Email email = AlertEmailComposer.fired(new IncidentLifecycleEvent.Fired(
                500L, 12L, 123L, 1L, Severity.HIGH, "HTTP_500", "Server error HTTP 503", STARTED), "https://console.example");

        assertThat(email.subject()).isEqualTo("[PulseGate] HIGH: HTTP_500 on endpoint 123");
        assertThat(email.text())
                .contains("Incident #500 opened")
                .contains("Server error HTTP 503")
                .contains("2026-03-01 10:36:00 UTC")
                .contains("https://console.example/incidents/500");
        assertThat(email.html()).contains("href=\"https://console.example/incidents/500\"");
    }

    @Test
    void htmlEscapesTextThatCameFromProbedResponses() {
        AlertEmailComposer.Email email = AlertEmailComposer.fired(new IncidentLifecycleEvent.Fired(
                1L, 1L, 1L, 1L, Severity.LOW, "DOWN", "<script>alert(1)</script>", STARTED), "https://console.example/");

        assertThat(email.html()).doesNotContain("<script>").contains("&lt;script&gt;");
        assertThat(email.text()).contains("https://console.example/incidents/1");
    }

    @Test
    void resolvedEmailStatesHowLongItLasted() {
        AlertEmailComposer.Email email = AlertEmailComposer.resolved(new IncidentLifecycleEvent.Resolved(
                500L, 123L, 1L, "LATENCY>1000", Incident.Resolution.RULE_CHANGED, STARTED, STARTED.plusSeconds(1500)),
                "https://console.example");

        assertThat(email.subject()).isEqualTo("[PulseGate] Resolved: LATENCY>1000 on endpoint 123");
        assertThat(email.text()).contains("Resolved after 25m 0s (rule changed).");
    }

    @Test
    void durationsReadNaturally() {
        assertThat(AlertEmailComposer.describe(Duration.ofSeconds(42))).isEqualTo("42s");
        assertThat(AlertEmailComposer.describe(Duration.ofSeconds(185))).isEqualTo("3m 5s");
        assertThat(AlertEmailComposer.describe(Duration.ofMinutes(135))).isEqualTo("2h 15m");
        assertThat(AlertEmailComposer.describe(Duration.ofSeconds(-3))).isEqualTo("0s");
    }
}
