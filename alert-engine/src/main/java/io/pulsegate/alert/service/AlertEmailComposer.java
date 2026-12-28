package io.pulsegate.alert.service;

import java.time.Duration;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAccessor;
import java.util.Locale;

import org.springframework.web.util.HtmlUtils;

/**
 * Builds the alert emails. Every value that reaches the HTML part is
 * escaped: descriptions carry text derived from probed responses, which an
 * endpoint owner does not fully control.
 */
public final class AlertEmailComposer {

    private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss 'UTC'").withZone(ZoneOffset.UTC);

    private AlertEmailComposer() {
    }

    public static Email fired(IncidentLifecycleEvent.Fired fired, String consoleUrl) {
        String subject = "[PulseGate] %s: %s on endpoint %d".formatted(fired.severity(), fired.condition(), fired.endpointId());
        String link = incidentLink(consoleUrl, fired.incidentId());
        String description = fired.description() == null ? fired.condition() : fired.description();
        String text = """
                Incident #%d opened

                Severity:  %s
                Condition: %s
                Endpoint:  %d
                Started:   %s

                %s

                %s
                """.formatted(fired.incidentId(), fired.severity(), fired.condition(), fired.endpointId(),
                format(fired.firedAt()), description, link);
        String html = page("#ef4444", "Incident #" + fired.incidentId() + " opened", description, link, new String[][] {
                {"Severity", fired.severity().name()},
                {"Condition", fired.condition()},
                {"Endpoint", Long.toString(fired.endpointId())},
                {"Started", format(fired.firedAt())},
        });
        return new Email(subject, text, html);
    }

    public static Email resolved(IncidentLifecycleEvent.Resolved resolved, String consoleUrl) {
        String subject = "[PulseGate] Resolved: %s on endpoint %d".formatted(resolved.condition(), resolved.endpointId());
        String link = incidentLink(consoleUrl, resolved.incidentId());
        String duration = describe(Duration.between(resolved.startedAt(), resolved.resolvedAt()));
        String summary = "Resolved after " + duration + " (" + resolved.resolution().name().toLowerCase(Locale.ROOT).replace('_', ' ') + ").";
        String text = """
                Incident #%d resolved

                Condition: %s
                Endpoint:  %d
                Started:   %s
                Resolved:  %s

                %s

                %s
                """.formatted(resolved.incidentId(), resolved.condition(), resolved.endpointId(),
                format(resolved.startedAt()), format(resolved.resolvedAt()), summary, link);
        String html = page("#10b981", "Incident #" + resolved.incidentId() + " resolved", summary, link, new String[][] {
                {"Condition", resolved.condition()},
                {"Endpoint", Long.toString(resolved.endpointId())},
                {"Started", format(resolved.startedAt())},
                {"Resolved", format(resolved.resolvedAt())},
        });
        return new Email(subject, text, html);
    }

    static String describe(Duration duration) {
        long seconds = Math.max(0, duration.toSeconds());
        if (seconds < 60) {
            return seconds + "s";
        }
        if (seconds < 3600) {
            return (seconds / 60) + "m " + (seconds % 60) + "s";
        }
        return (seconds / 3600) + "h " + (seconds % 3600 / 60) + "m";
    }

    private static String page(String accent, String heading, String summary, String link, String[][] rows) {
        StringBuilder table = new StringBuilder();
        for (String[] row : rows) {
            table.append("<tr><td style=\"padding:4px 16px 4px 0;color:#71717a\">").append(HtmlUtils.htmlEscape(row[0]))
                    .append("</td><td style=\"padding:4px 0;font-family:monospace\">").append(HtmlUtils.htmlEscape(row[1]))
                    .append("</td></tr>");
        }
        return """
                <!DOCTYPE html>
                <html><body style="margin:0;padding:24px;background:#09090b;color:#fafafa;font-family:Inter,Arial,sans-serif">
                <div style="max-width:560px;margin:0 auto;background:#18181b;border:1px solid #3f3f46;border-left:3px solid %s;border-radius:8px;padding:24px">
                <h1 style="margin:0 0 12px;font-size:18px;font-weight:600">%s</h1>
                <p style="margin:0 0 16px;color:#a1a1aa">%s</p>
                <table style="border-collapse:collapse;font-size:14px">%s</table>
                <p style="margin:24px 0 0"><a href="%s" style="color:#3b82f6">View incident</a></p>
                </div></body></html>
                """.formatted(accent, HtmlUtils.htmlEscape(heading), HtmlUtils.htmlEscape(summary), table,
                HtmlUtils.htmlEscape(link));
    }

    private static String incidentLink(String consoleUrl, long incidentId) {
        String base = consoleUrl.endsWith("/") ? consoleUrl.substring(0, consoleUrl.length() - 1) : consoleUrl;
        return base + "/incidents/" + incidentId;
    }

    private static String format(TemporalAccessor instant) {
        return TIMESTAMP.format(instant);
    }

    public record Email(String subject, String text, String html) {
    }
}
