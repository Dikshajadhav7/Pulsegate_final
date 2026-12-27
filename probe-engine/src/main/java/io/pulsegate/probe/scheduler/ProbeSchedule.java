package io.pulsegate.probe.scheduler;

import java.util.List;

/**
 * Derives a Quartz cron expression from a probe frequency. Only frequencies
 * that divide an hour or a day evenly are accepted, because cron cannot
 * express "every 7 minutes" without drifting at the hour boundary.
 *
 * <p>Each endpoint is offset by its id, so a thousand endpoints on a
 * five-minute schedule spread across the interval instead of all firing at
 * second zero and saturating the scheduler thread pool.
 */
public final class ProbeSchedule {

    public static final List<Integer> ALLOWED_FREQUENCIES =
            List.of(1, 2, 3, 4, 5, 6, 10, 12, 15, 20, 30, 60, 120, 180, 240, 360, 480, 720, 1440);

    private ProbeSchedule() {
    }

    public static boolean isAllowed(int frequencyMinutes) {
        return ALLOWED_FREQUENCIES.contains(frequencyMinutes);
    }

    public static String cronFor(long endpointId, int frequencyMinutes) {
        if (!isAllowed(frequencyMinutes)) {
            throw new IllegalArgumentException("Unsupported probe frequency: " + frequencyMinutes + " minutes");
        }
        long second = endpointId % 60;
        if (frequencyMinutes < 60) {
            long minuteOffset = endpointId % frequencyMinutes;
            return "%d %d/%d * * * ?".formatted(second, minuteOffset, frequencyMinutes);
        }
        int frequencyHours = frequencyMinutes / 60;
        long minute = (endpointId / 60) % 60;
        long hourOffset = endpointId % frequencyHours;
        if (frequencyHours == 24) {
            // Quartz rejects an hour increment of 24, so daily is a fixed hour.
            return "%d %d %d * * ?".formatted(second, minute, hourOffset);
        }
        return "%d %d %d/%d * * ?".formatted(second, minute, hourOffset, frequencyHours);
    }
}
