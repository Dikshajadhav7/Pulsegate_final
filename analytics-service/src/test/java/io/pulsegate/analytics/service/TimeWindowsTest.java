package io.pulsegate.analytics.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;

import io.pulsegate.common.web.ApiException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class TimeWindowsTest {

    @Test
    void parsesCompactWindows() {
        assertThat(TimeWindows.parse("15m")).isEqualTo(Duration.ofMinutes(15));
        assertThat(TimeWindows.parse("24h")).isEqualTo(Duration.ofHours(24));
        assertThat(TimeWindows.parse("30d")).isEqualTo(Duration.ofDays(30));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "24", "h", "0h", "91d", "-1h", "1w", "24 h"})
    void rejectsMalformedOrOversizedWindows(String value) {
        assertThatThrownBy(() -> TimeWindows.parse(value)).isInstanceOf(ApiException.class);
    }

    @Test
    void choosesBucketsThatKeepChartsUnderAFewHundredPoints() {
        for (String window : new String[] {"1h", "24h", "7d", "30d", "90d"}) {
            Duration duration = TimeWindows.parse(window);
            assertThat(duration.dividedBy(TimeWindows.defaultBucket(duration))).isLessThanOrEqualTo(180);
        }
    }
}
