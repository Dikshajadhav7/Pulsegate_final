package io.pulsegate.analytics.service;

import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.pulsegate.common.web.ApiException;

public final class TimeWindows {

    private static final Pattern WINDOW = Pattern.compile("^(\\d{1,4})([mhd])$");
    static final Duration MAX_WINDOW = Duration.ofDays(90);

    private TimeWindows() {
    }

    /** Parses compact windows such as 15m, 24h or 30d. */
    public static Duration parse(String value) {
        Matcher matcher = WINDOW.matcher(value == null ? "" : value.trim());
        if (!matcher.matches()) {
            throw ApiException.badRequest("Window must look like 15m, 24h or 7d");
        }
        long amount = Long.parseLong(matcher.group(1));
        Duration window = switch (matcher.group(2)) {
            case "m" -> Duration.ofMinutes(amount);
            case "h" -> Duration.ofHours(amount);
            default -> Duration.ofDays(amount);
        };
        if (window.isZero() || window.compareTo(MAX_WINDOW) > 0) {
            throw ApiException.badRequest("Window must be between 1m and 90d");
        }
        return window;
    }

    /**
     * Picks a bucket width that yields roughly 100 points or fewer, enough for
     * a smooth chart without shipping thousands of rows to the browser.
     */
    public static Duration defaultBucket(Duration window) {
        if (window.compareTo(Duration.ofHours(1)) <= 0) {
            return Duration.ofMinutes(1);
        }
        if (window.compareTo(Duration.ofHours(24)) <= 0) {
            return Duration.ofMinutes(15);
        }
        if (window.compareTo(Duration.ofDays(7)) <= 0) {
            return Duration.ofHours(2);
        }
        return Duration.ofHours(12);
    }
}
