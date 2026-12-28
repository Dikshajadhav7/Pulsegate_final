package io.pulsegate.alert.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.retry.RetryConfig;
import io.github.resilience4j.retry.RetryRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.pulsegate.alert.client.WorkspaceDirectoryClient;
import io.pulsegate.alert.config.NotificationProperties;
import io.pulsegate.alert.kafka.AlertEventProducer;
import io.pulsegate.alert.kafka.OutboundEvents;
import io.pulsegate.alert.model.Severity;
import jakarta.mail.Address;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;

class EmailNotificationServiceTest {

    private static final Instant NOW = Instant.parse("2026-03-01T12:00:00Z");
    private static final IncidentLifecycleEvent.Fired FIRED = new IncidentLifecycleEvent.Fired(
            100L, 3L, 42L, 7L, Severity.CRITICAL, "LATENCY>1000", "Latency 1540ms exceeded 1000ms", NOW);

    private final JavaMailSender mailSender = mock(JavaMailSender.class);
    private final WorkspaceDirectoryClient directoryClient = mock(WorkspaceDirectoryClient.class);
    private final IncidentService incidentService = mock(IncidentService.class);
    private final AlertEventProducer producer = mock(AlertEventProducer.class);
    private CircuitBreakerRegistry circuitBreakers;
    private EmailNotificationService service;

    @BeforeEach
    void setUp() {
        NotificationProperties properties = new NotificationProperties(
                new NotificationProperties.EmailChannel(true, "alerts@pulsegate.test", true),
                "https://console.pulsegate.test/", "http://auth-service", Duration.ofSeconds(2));
        RetryRegistry retries = RetryRegistry.of(RetryConfig.custom()
                .maxAttempts(3)
                .waitDuration(Duration.ofMillis(1))
                .ignoreExceptions(CallNotPermittedException.class, MailAuthenticationException.class)
                .build());
        circuitBreakers = CircuitBreakerRegistry.ofDefaults();
        service = new EmailNotificationService(mailSender, directoryClient, incidentService, producer, properties,
                retries, circuitBreakers, new SimpleMeterRegistry(), Clock.fixed(NOW, ZoneOffset.UTC));
        when(mailSender.createMimeMessage()).thenAnswer(invocation -> new MimeMessage((Session) null));
        when(directoryClient.members(7L)).thenReturn(List.of(
                new WorkspaceDirectoryClient.Member(1L, "owner@example.com", "OWNER"),
                new WorkspaceDirectoryClient.Member(2L, "oncall@example.com", "MEMBER"),
                new WorkspaceDirectoryClient.Member(3L, "owner@example.com", "ADMIN")));
    }

    @Test
    void sendsOneMessageToEveryMemberInBcc() throws Exception {
        service.notifyFired(FIRED);

        ArgumentCaptor<MimeMessage> sent = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender).send(sent.capture());
        MimeMessage message = sent.getValue();
        assertThat(message.getSubject()).isEqualTo("[PulseGate] CRITICAL: LATENCY>1000 on endpoint 42");
        assertThat(addresses(message.getRecipients(Message.RecipientType.BCC)))
                .containsExactly("owner@example.com", "oncall@example.com");
        assertThat(addresses(message.getRecipients(Message.RecipientType.TO))).containsExactly("alerts@pulsegate.test");
        verify(incidentService).recordNotification(eq(100L), eq(true), anyString());
    }

    @Test
    void transientSmtpFailureIsRetried() throws Exception {
        doThrow(new MailSendException("greylisted")).doNothing().when(mailSender).send(any(MimeMessage.class));

        service.notifyFired(FIRED);

        verify(mailSender, times(2)).send(any(MimeMessage.class));
        verify(incidentService).recordNotification(eq(100L), eq(true), anyString());
        verify(producer, never()).publishDeliveryFailure(any());
    }

    @Test
    void exhaustedRetriesAreRecordedAndPublished() throws Exception {
        MailSendException timeout = new MailSendException("send failed",
                new MessagingException("io", new SocketTimeoutException("Read timed out")));
        doThrow(timeout).when(mailSender).send(any(MimeMessage.class));

        service.notifyFired(FIRED);

        ArgumentCaptor<OutboundEvents.NotificationDeliveryFailed> failure =
                ArgumentCaptor.forClass(OutboundEvents.NotificationDeliveryFailed.class);
        verify(producer).publishDeliveryFailure(failure.capture());
        assertThat(failure.getValue()).isEqualTo(
                new OutboundEvents.NotificationDeliveryFailed(100L, "EMAIL", "SMTP_TIMEOUT", NOW, 3));
        verify(incidentService).recordNotification(100L, false, "Email not delivered: SMTP_TIMEOUT");
    }

    @Test
    void authenticationFailureIsNotRetried() throws Exception {
        doThrow(new MailAuthenticationException("535 bad credentials")).when(mailSender).send(any(MimeMessage.class));

        service.notifyFired(FIRED);

        verify(mailSender, times(1)).send(any(MimeMessage.class));
        ArgumentCaptor<OutboundEvents.NotificationDeliveryFailed> failure =
                ArgumentCaptor.forClass(OutboundEvents.NotificationDeliveryFailed.class);
        verify(producer).publishDeliveryFailure(failure.capture());
        assertThat(failure.getValue().reason()).isEqualTo("SMTP_AUTH");
        assertThat(failure.getValue().attempts()).isEqualTo(1);
    }

    @Test
    void openCircuitFailsWithoutTouchingSmtp() throws Exception {
        circuitBreakers.circuitBreaker("smtp").transitionToOpenState();

        service.notifyFired(FIRED);

        verify(mailSender, never()).send(any(MimeMessage.class));
        ArgumentCaptor<OutboundEvents.NotificationDeliveryFailed> failure =
                ArgumentCaptor.forClass(OutboundEvents.NotificationDeliveryFailed.class);
        verify(producer).publishDeliveryFailure(failure.capture());
        assertThat(failure.getValue().reason()).isEqualTo("SMTP_CIRCUIT_OPEN");
        assertThat(circuitBreakers.circuitBreaker("smtp").getState()).isEqualTo(CircuitBreaker.State.OPEN);
    }

    @Test
    void unreachableDirectoryIsADeliveryFailure() throws Exception {
        when(directoryClient.members(7L)).thenThrow(new IllegalStateException("auth-service down"));

        service.notifyFired(FIRED);

        verify(mailSender, never()).send(any(MimeMessage.class));
        ArgumentCaptor<OutboundEvents.NotificationDeliveryFailed> failure =
                ArgumentCaptor.forClass(OutboundEvents.NotificationDeliveryFailed.class);
        verify(producer).publishDeliveryFailure(failure.capture());
        assertThat(failure.getValue().reason()).isEqualTo("RECIPIENTS_UNAVAILABLE");
        assertThat(failure.getValue().attempts()).isZero();
    }

    @Test
    void workspaceWithoutAddressesIsReported() throws Exception {
        when(directoryClient.members(7L)).thenReturn(List.of());

        service.notifyFired(FIRED);

        verify(incidentService).recordNotification(100L, false, "Email not delivered: NO_RECIPIENTS");
    }

    @Test
    void classifiesUnreachableServers() {
        MailSendException refused = new MailSendException("connect failed",
                new MessagingException("Could not connect", new ConnectException("Connection refused")));

        assertThat(EmailNotificationService.classify(refused)).isEqualTo("SMTP_UNREACHABLE");
        assertThat(EmailNotificationService.classify(new MailSendException("550 rejected"))).isEqualTo("SMTP_ERROR");
    }

    @Test
    void findsNetworkFailuresReportedPerMessage() {
        // How JavaMailSenderImpl reports a server whose name does not resolve:
        // no cause, only the failed-message map.
        MailSendException unresolved = new MailSendException(Map.of(
                "message", new MessagingException("Couldn't connect to host", new UnknownHostException("mailhog"))));

        assertThat(EmailNotificationService.classify(unresolved)).isEqualTo("SMTP_UNREACHABLE");
    }

    private static List<String> addresses(Address[] addresses) {
        return addresses == null ? List.of() : Arrays.stream(addresses).map(Address::toString).toList();
    }
}
