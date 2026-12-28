package io.pulsegate.alert.service;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryRegistry;
import io.micrometer.core.instrument.MeterRegistry;
import io.pulsegate.alert.client.WorkspaceDirectoryClient;
import io.pulsegate.alert.config.NotificationProperties;
import io.pulsegate.alert.kafka.AlertEventProducer;
import io.pulsegate.alert.kafka.OutboundEvents;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/**
 * Sends alert emails to every member of the incident's workspace. Each
 * outcome lands on the incident's timeline; a delivery that fails after
 * retries is also published to notification.delivery_failed so another
 * channel, or a person, can pick it up.
 */
@Service
public class EmailNotificationService {

    private static final Logger log = LoggerFactory.getLogger(EmailNotificationService.class);
    static final String CHANNEL = "EMAIL";

    private final JavaMailSender mailSender;
    private final WorkspaceDirectoryClient directoryClient;
    private final IncidentService incidentService;
    private final AlertEventProducer producer;
    private final NotificationProperties properties;
    private final Retry retry;
    private final CircuitBreaker circuitBreaker;
    private final MeterRegistry meterRegistry;
    private final Clock clock;

    public EmailNotificationService(
            JavaMailSender mailSender,
            WorkspaceDirectoryClient directoryClient,
            IncidentService incidentService,
            AlertEventProducer producer,
            NotificationProperties properties,
            RetryRegistry retryRegistry,
            CircuitBreakerRegistry circuitBreakerRegistry,
            MeterRegistry meterRegistry,
            Clock clock) {
        this.mailSender = mailSender;
        this.directoryClient = directoryClient;
        this.incidentService = incidentService;
        this.producer = producer;
        this.properties = properties;
        this.retry = retryRegistry.retry("smtp");
        this.circuitBreaker = circuitBreakerRegistry.circuitBreaker("smtp");
        this.meterRegistry = meterRegistry;
        this.clock = clock;
    }

    @Async("notificationExecutor")
    public void notifyFired(IncidentLifecycleEvent.Fired fired) {
        if (properties.email().enabled()) {
            deliver(fired.incidentId(), fired.workspaceId(), AlertEmailComposer.fired(fired, properties.consoleUrl()));
        }
    }

    @Async("notificationExecutor")
    public void notifyResolved(IncidentLifecycleEvent.Resolved resolved) {
        if (properties.email().enabled() && properties.email().sendResolved()) {
            deliver(resolved.incidentId(), resolved.workspaceId(), AlertEmailComposer.resolved(resolved, properties.consoleUrl()));
        }
    }

    /**
     * One message with every member in Bcc, so recipients do not see each
     * other's addresses and a single SMTP transaction covers the workspace.
     */
    void deliver(long incidentId, long workspaceId, AlertEmailComposer.Email email) {
        List<String> recipients;
        try {
            recipients = directoryClient.members(workspaceId).stream()
                    .map(WorkspaceDirectoryClient.Member::email)
                    .filter(address -> address != null && !address.isBlank())
                    .distinct()
                    .toList();
        } catch (RuntimeException exception) {
            fail(incidentId, "RECIPIENTS_UNAVAILABLE", 0, exception);
            return;
        }
        if (recipients.isEmpty()) {
            fail(incidentId, "NO_RECIPIENTS", 0, null);
            return;
        }

        AtomicInteger attempts = new AtomicInteger();
        try {
            MimeMessage message = build(email, recipients);
            Retry.decorateRunnable(retry, CircuitBreaker.decorateRunnable(circuitBreaker, () -> {
                attempts.incrementAndGet();
                mailSender.send(message);
            })).run();
        } catch (RuntimeException exception) {
            fail(incidentId, classify(exception), attempts.get(), exception);
            return;
        }
        meterRegistry.counter("pulsegate.alert.notifications", "channel", CHANNEL, "outcome", "delivered").increment();
        log.info("Emailed incident {} to {} recipients", incidentId, recipients.size());
        incidentService.recordNotification(incidentId, true,
                "Email \"" + email.subject() + "\" sent to " + recipients.size() + " recipient(s)");
    }

    private MimeMessage build(AlertEmailComposer.Email email, List<String> recipients) {
        MimeMessage message = mailSender.createMimeMessage();
        try {
            MimeMessageHelper helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
            helper.setFrom(properties.email().from());
            helper.setTo(properties.email().from());
            helper.setBcc(recipients.toArray(String[]::new));
            helper.setSubject(email.subject());
            helper.setText(email.text(), email.html());
        } catch (MessagingException exception) {
            throw new IllegalStateException("Could not assemble alert email", exception);
        }
        return message;
    }

    private void fail(long incidentId, String reason, int attempts, Throwable cause) {
        meterRegistry.counter("pulsegate.alert.notifications", "channel", CHANNEL, "outcome", "failed").increment();
        log.warn("Email for incident {} failed after {} attempt(s): {} {}", incidentId, attempts, reason,
                cause == null ? "" : cause.toString());
        incidentService.recordNotification(incidentId, false, "Email not delivered: " + reason);
        try {
            producer.publishDeliveryFailure(new OutboundEvents.NotificationDeliveryFailed(
                    incidentId, CHANNEL, reason, clock.instant(), attempts));
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        } catch (Exception exception) {
            log.warn("Could not publish delivery failure for incident {}: {}", incidentId, exception.toString());
        }
    }

    static String classify(Throwable failure) {
        if (failure instanceof CallNotPermittedException) {
            return "SMTP_CIRCUIT_OPEN";
        }
        if (failure instanceof MailAuthenticationException) {
            return "SMTP_AUTH";
        }
        // Jakarta Mail reports the network failure through getNextException
        // and Spring through per-message failures, neither of which is a
        // cause, so all three links are followed. The bound guards against
        // chains that loop back on themselves.
        Deque<Throwable> pending = new ArrayDeque<>(List.of(failure));
        for (int visited = 0; !pending.isEmpty() && visited < 20; visited++) {
            Throwable current = pending.pop();
            if (current instanceof SocketTimeoutException) {
                return "SMTP_TIMEOUT";
            }
            if (current instanceof ConnectException || current instanceof UnknownHostException) {
                return "SMTP_UNREACHABLE";
            }
            if (current.getCause() != null && current.getCause() != current) {
                pending.add(current.getCause());
            }
            if (current instanceof MessagingException messaging && messaging.getNextException() != null) {
                pending.add(messaging.getNextException());
            }
            if (current instanceof MailSendException send) {
                pending.addAll(send.getFailedMessages().values());
            }
        }
        return "SMTP_ERROR";
    }
}
