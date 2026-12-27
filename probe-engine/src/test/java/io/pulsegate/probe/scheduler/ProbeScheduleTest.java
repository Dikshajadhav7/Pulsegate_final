package io.pulsegate.probe.scheduler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.text.ParseException;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.HashSet;
import java.util.Set;
import java.util.TimeZone;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.quartz.CronExpression;

class ProbeScheduleTest {

    private static final Instant START = Instant.parse("2025-01-15T00:00:00Z");

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 5, 15, 30, 60, 120, 360, 1440})
    void consecutiveFiringsAreExactlyOneIntervalApart(int frequencyMinutes) throws ParseException {
        CronExpression cron = utcCron(ProbeSchedule.cronFor(4321L, frequencyMinutes));

        Date first = cron.getNextValidTimeAfter(Date.from(START));
        Date second = cron.getNextValidTimeAfter(first);
        Date third = cron.getNextValidTimeAfter(second);

        Duration interval = Duration.ofMinutes(frequencyMinutes);
        assertThat(Duration.between(first.toInstant(), second.toInstant())).isEqualTo(interval);
        assertThat(Duration.between(second.toInstant(), third.toInstant())).isEqualTo(interval);
    }

    @Test
    void spreadsEndpointsSharingAFrequencyAcrossDifferentSeconds() throws ParseException {
        Set<Instant> firstFirings = new HashSet<>();
        for (long endpointId = 1; endpointId <= 60; endpointId++) {
            firstFirings.add(utcCron(ProbeSchedule.cronFor(endpointId, 5))
                    .getNextValidTimeAfter(Date.from(START)).toInstant());
        }

        assertThat(firstFirings).hasSize(60);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 7, 45, 90, 1441})
    void rejectsFrequenciesThatCronCannotRepresentWithoutDrift(int frequencyMinutes) {
        assertThat(ProbeSchedule.isAllowed(frequencyMinutes)).isFalse();
        assertThatThrownBy(() -> ProbeSchedule.cronFor(1L, frequencyMinutes))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static CronExpression utcCron(String expression) throws ParseException {
        CronExpression cron = new CronExpression(expression);
        cron.setTimeZone(TimeZone.getTimeZone("UTC"));
        return cron;
    }
}
