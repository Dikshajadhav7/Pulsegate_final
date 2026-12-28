package io.pulsegate.probe.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.http.HttpHeaders;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ExtractionRulesTest {

    private static final HttpHeaders HEADERS = HttpHeaders.of(Map.of("X-Trace", List.of("t-1")), (name, value) -> true);

    @Test
    void extractsJsonPathAndHeaderValuesSeparatedBySemicolonsOrNewlines() {
        ExtractionRules rules = ExtractionRules.parse("token=$.auth.token;\n count = $.items.length() ; trace=header:x-trace");

        Map<String, String> values = rules.extract("{\"auth\":{\"token\":\"abc\"},\"items\":[1,2,3]}", HEADERS);

        assertThat(values).containsExactlyInAnyOrderEntriesOf(Map.of("token", "abc", "count", "3", "trace", "t-1"));
    }

    @Test
    void leavesVariablesUnsetWhenThePathIsMissingOrTheBodyIsNotJson() {
        ExtractionRules rules = ExtractionRules.parse("token=$.missing; trace=header:X-Trace");

        assertThat(rules.extract("{\"other\":1}", HEADERS)).containsOnlyKeys("trace");
        assertThat(rules.extract("<html>oops</html>", HEADERS)).containsOnlyKeys("trace");
    }

    @Test
    void treatsBlankDefinitionsAsNoRules() {
        assertThat(ExtractionRules.parse("  ").isEmpty()).isTrue();
        assertThat(ExtractionRules.parse(null).isEmpty()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"token", "=$.a", "1bad=$.a", "token=data.token", "token=$.[[", "token=header:"})
    void rejectsMalformedRules(String definition) {
        assertThatThrownBy(() -> ExtractionRules.parse(definition)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rendersPlaceholdersAndRejectsUnknownOnes() {
        assertThat(TemplateRenderer.render("https://x/{{ id }}?t={{token}}", Map.of("id", "7", "token", "a$b")))
                .isEqualTo("https://x/7?t=a$b");
        assertThatThrownBy(() -> TemplateRenderer.render("https://x/{{nope}}", Map.of()))
                .isInstanceOf(TemplateRenderer.UnresolvedVariableException.class)
                .hasMessageContaining("nope");
    }
}
