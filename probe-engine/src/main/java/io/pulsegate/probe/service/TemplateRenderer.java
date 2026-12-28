package io.pulsegate.probe.service;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Substitutes {@code {{name}}} placeholders. Values are inserted verbatim,
 * so a value placed in a query string must already be URL-safe; tokens and
 * ids, the usual extracted values, are.
 */
public final class TemplateRenderer {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{\\s*([A-Za-z_][A-Za-z0-9_]*)\\s*}}");

    private TemplateRenderer() {
    }

    public static String render(String template, Map<String, String> variables) {
        Matcher matcher = PLACEHOLDER.matcher(template);
        StringBuilder rendered = new StringBuilder();
        while (matcher.find()) {
            String name = matcher.group(1);
            String value = variables.get(name);
            if (value == null) {
                throw new UnresolvedVariableException(name);
            }
            matcher.appendReplacement(rendered, Matcher.quoteReplacement(value));
        }
        matcher.appendTail(rendered);
        return rendered.toString();
    }

    public static class UnresolvedVariableException extends RuntimeException {

        private final String variable;

        public UnresolvedVariableException(String variable) {
            super("Unresolved variable {{" + variable + "}}");
            this.variable = variable;
        }

        public String variable() {
            return variable;
        }
    }
}
