package io.pulsegate.probe.service;

import java.net.http.HttpHeaders;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import com.jayway.jsonpath.DocumentContext;
import com.jayway.jsonpath.InvalidJsonException;
import com.jayway.jsonpath.InvalidPathException;
import com.jayway.jsonpath.JsonPath;
import com.jayway.jsonpath.PathNotFoundException;

/**
 * Parses and applies extractor definitions such as
 * {@code token=$.data.accessToken; requestId=header:X-Request-Id}.
 * Rules are separated by semicolons or newlines; a rule whose value cannot be
 * found simply produces no variable, and the step that needs it fails with
 * an unresolved-variable error that names it.
 */
public final class ExtractionRules {

    private static final Pattern RULE_SEPARATOR = Pattern.compile("[;\\n]");
    private static final Pattern VARIABLE_NAME = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");
    private static final String HEADER_PREFIX = "header:";

    private final List<Rule> rules;

    private ExtractionRules(List<Rule> rules) {
        this.rules = rules;
    }

    public static ExtractionRules parse(String definition) {
        if (definition == null || definition.isBlank()) {
            return new ExtractionRules(List.of());
        }
        List<Rule> rules = new ArrayList<>();
        for (String rawRule : RULE_SEPARATOR.split(definition)) {
            String rule = rawRule.trim();
            if (rule.isEmpty()) {
                continue;
            }
            int equals = rule.indexOf('=');
            if (equals <= 0) {
                throw new IllegalArgumentException("Extractor rule must be name=expression: " + rule);
            }
            String variable = rule.substring(0, equals).trim();
            String expression = rule.substring(equals + 1).trim();
            if (!VARIABLE_NAME.matcher(variable).matches()) {
                throw new IllegalArgumentException("Invalid variable name: " + variable);
            }
            rules.add(toRule(variable, expression));
        }
        return new ExtractionRules(List.copyOf(rules));
    }

    private static Rule toRule(String variable, String expression) {
        if (expression.regionMatches(true, 0, HEADER_PREFIX, 0, HEADER_PREFIX.length())) {
            String header = expression.substring(HEADER_PREFIX.length()).trim();
            if (header.isEmpty()) {
                throw new IllegalArgumentException("Header name missing for variable " + variable);
            }
            return new Rule(variable, header, null);
        }
        if (!expression.startsWith("$")) {
            throw new IllegalArgumentException("Expression for " + variable + " must be a JSONPath ($...) or header:Name");
        }
        try {
            return new Rule(variable, null, JsonPath.compile(expression));
        } catch (InvalidPathException exception) {
            throw new IllegalArgumentException("Invalid JSONPath for " + variable + ": " + exception.getMessage(), exception);
        }
    }

    public boolean isEmpty() {
        return rules.isEmpty();
    }

    public Map<String, String> extract(String body, HttpHeaders headers) {
        Map<String, String> variables = new LinkedHashMap<>();
        DocumentContext document = null;
        boolean bodyUnparseable = false;
        for (Rule rule : rules) {
            if (rule.header() != null) {
                if (headers != null) {
                    headers.firstValue(rule.header()).ifPresent(value -> variables.put(rule.variable(), value));
                }
                continue;
            }
            if (bodyUnparseable || body == null || body.isBlank()) {
                continue;
            }
            try {
                if (document == null) {
                    document = JsonPath.parse(body);
                }
                Object value = document.read(rule.path());
                if (value != null) {
                    variables.put(rule.variable(), String.valueOf(value));
                }
            } catch (InvalidJsonException exception) {
                bodyUnparseable = true;
            } catch (PathNotFoundException exception) {
                // Leave the variable unset; the consuming step reports it.
            }
        }
        return variables;
    }

    private record Rule(String variable, String header, JsonPath path) {
    }
}
