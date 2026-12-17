/*
 *  Copyright (c) 2026, WSO2 LLC. (http://www.wso2.com).
 *
 *  WSO2 LLC. licenses this file to you under the Apache License,
 *  Version 2.0 (the "License"); you may not use this file except
 *  in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing,
 *  software distributed under the License is distributed on an
 *  "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 *  KIND, either express or implied.  See the License for the
 *  specific language governing permissions and limitations
 *  under the License.
 */
package synapse.converter.bir.mediators.enrich;

import org.jetbrains.annotations.NotNull;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Translates the inline JSON of an enrich source, including its {@code {expression}} placeholders, into a
 * Ballerina expression. Only strict JSON is accepted, although MI also parses some lenient forms.
 */
public final class InlineJson {

    // Same pattern as Synapse's InlineExpressionUtil.
    private static final Pattern EXPRESSION = Pattern.compile("\\{([^\\s\",<>}\\]]+)}");
    private static final Pattern NUMBER = Pattern.compile("-?(0|[1-9]\\d*)(\\.\\d+)?([eE][+-]?\\d+)?");
    private static final Pattern UNQUOTED_STRING = Pattern.compile("[^\\s/\\\\;#={}\\[\\]:,]+");
    private static final Pattern HEX_DIGITS = Pattern.compile("[0-9a-fA-F]+");
    private static final int UNICODE_ESCAPE_LENGTH = 4;
    private static final int MAX_DECIMAL_EXPONENT = 6144;
    private static final int MIN_DECIMAL_EXPONENT = -6143;

    private final String text;
    private final Function<String, Optional<Placeholder>> resolver;
    private int position;

    private InlineJson(String text, Function<String, Optional<Placeholder>> resolver) {
        this.text = text;
        this.resolver = resolver;
    }

    /**
     * @param asJson   the Ballerina for an unquoted placeholder, whose value is read as JSON
     * @param asString the Ballerina for a placeholder inside a JSON string
     */
    public record Placeholder(String asJson, String asString) {
    }

    public enum Kind {
        // An object or array.
        STRUCTURE,
        // text holds the decoded string.
        STRING,
        // A number, boolean or null.
        OTHER,
        // Unquoted text Gson cannot read as one JSON string, such as two words.
        PLAIN_TEXT,
        // Known only at runtime.
        DYNAMIC
    }

    public record Parsed(Kind kind, String expression, String text) {
    }

    @NotNull
    public static Optional<Parsed> parse(String text, Function<String, Optional<Placeholder>> resolver) {
        assert text != null && resolver != null : "text and resolver must not be null";
        String trimmed = text.trim();
        try {
            InlineJson reader = new InlineJson(trimmed, resolver);
            Parsed parsed = reader.readValue();
            reader.skipWhitespace();
            if (reader.position == trimmed.length()) {
                return Optional.of(parsed);
            }
        } catch (InvalidJsonException e) {
            // Not strict JSON; a bare word such as DONE is still usable as text.
        }
        boolean looksStructured = trimmed.startsWith("{") || trimmed.startsWith("[") || trimmed.startsWith("\"");
        if (looksStructured || containsExpression(trimmed) || NUMBER.matcher(trimmed).matches()) {
            return Optional.empty();
        }
        Kind kind = UNQUOTED_STRING.matcher(trimmed).matches() ? Kind.STRING : Kind.PLAIN_TEXT;
        return Optional.of(new Parsed(kind, BallerinaText.quote(trimmed), trimmed));
    }

    static boolean containsExpression(String text) {
        return EXPRESSION.matcher(text).find();
    }

    @NotNull
    private Parsed readValue() {
        skipWhitespace();
        char next = peek();
        if (next == '{') {
            Matcher expression = EXPRESSION.matcher(text).region(position, text.length());
            if (expression.lookingAt()) {
                position = expression.end();
                return new Parsed(Kind.DYNAMIC, resolve(expression.group(1)).asJson(), "");
            }
            return new Parsed(Kind.STRUCTURE, readObject(), "");
        }
        if (next == '[') {
            return new Parsed(Kind.STRUCTURE, readArray(), "");
        }
        if (next == '"') {
            return readString();
        }
        return new Parsed(Kind.OTHER, readKeywordOrNumber(), "");
    }

    @NotNull
    private String readObject() {
        // Gson keeps the last value of a repeated key, which a Ballerina mapping rejects.
        Map<String, String> fields = new LinkedHashMap<>();
        expect('{');
        skipWhitespace();
        boolean first = true;
        while (peek() != '}') {
            if (!first) {
                expect(',');
                skipWhitespace();
            }
            first = false;
            Parsed key = readString();
            if (key.kind() != Kind.STRING) {
                throw new InvalidJsonException();
            }
            skipWhitespace();
            expect(':');
            fields.put(key.text(), key.expression() + ": " + readValue().expression());
            skipWhitespace();
        }
        expect('}');
        return "{" + String.join(", ", fields.values()) + "}";
    }

    @NotNull
    private String readArray() {
        StringBuilder array = new StringBuilder("[");
        expect('[');
        skipWhitespace();
        boolean first = true;
        while (peek() != ']') {
            if (!first) {
                expect(',');
                array.append(", ");
            }
            first = false;
            array.append(readValue().expression());
            skipWhitespace();
        }
        expect(']');
        return array.append(']').toString();
    }

    @NotNull
    private Parsed readString() {
        expect('"');
        StringBuilder decoded = new StringBuilder();
        StringBuilder template = new StringBuilder();
        String onlyPlaceholder = null;
        int parts = 0;
        while (peek() != '"') {
            Matcher expression = EXPRESSION.matcher(text).region(position, text.length());
            if (expression.lookingAt()) {
                onlyPlaceholder = resolve(expression.group(1)).asString();
                template.append("${").append(onlyPlaceholder).append('}');
                position = expression.end();
                parts++;
                continue;
            }
            char c = readCharacter();
            decoded.append(c);
            boolean needsEscape = c == '`' || c == '$' || c == '\\';
            template.append(needsEscape ? "${" + BallerinaText.quote(String.valueOf(c)) + "}" : c);
        }
        expect('"');
        if (parts == 0) {
            return new Parsed(Kind.STRING, BallerinaText.quote(decoded.toString()), decoded.toString());
        }
        String value = parts == 1 && decoded.isEmpty() ? onlyPlaceholder : "string `" + template + "`";
        return new Parsed(Kind.DYNAMIC, value, "");
    }

    private char readCharacter() {
        char c = text.charAt(position++);
        if (c < ' ') {
            throw new InvalidJsonException();
        }
        if (c != '\\') {
            return c;
        }
        char escape = peek();
        position++;
        return switch (escape) {
            case '"', '\\', '/' -> escape;
            case 'b' -> '\b';
            case 'f' -> '\f';
            case 'n' -> '\n';
            case 'r' -> '\r';
            case 't' -> '\t';
            case 'u' -> readUnicodeEscape();
            default -> throw new InvalidJsonException();
        };
    }

    private char readUnicodeEscape() {
        int end = position + UNICODE_ESCAPE_LENGTH;
        if (end > text.length()) {
            throw new InvalidJsonException();
        }
        String digits = text.substring(position, end);
        if (!HEX_DIGITS.matcher(digits).matches()) {
            throw new InvalidJsonException();
        }
        position = end;
        return (char) Integer.parseInt(digits, 16);
    }

    @NotNull
    private String readKeywordOrNumber() {
        for (String keyword : new String[]{"true", "false", "null"}) {
            if (text.startsWith(keyword, position)) {
                position += keyword.length();
                return keyword;
            }
        }
        Matcher number = NUMBER.matcher(text).region(position, text.length());
        if (!number.lookingAt()) {
            throw new InvalidJsonException();
        }
        position = number.end();
        boolean isInteger = number.group(2) == null && number.group(3) == null;
        return numericLiteral(number.group(), isInteger);
    }

    // Ballerina rejects an int or float literal outside its range, but a decimal literal holds far more.
    @NotNull
    private static String numericLiteral(String number, boolean isInteger) {
        BigDecimal value;
        try {
            value = new BigDecimal(number);
        } catch (NumberFormatException e) {
            throw new InvalidJsonException();
        }
        double asFloat = value.doubleValue();
        boolean fits = isInteger ? value.toBigInteger().bitLength() < Long.SIZE
                : !Double.isInfinite(asFloat) && (asFloat != 0 || value.signum() == 0);
        if (fits) {
            return number;
        }
        long exponent = (long) value.precision() - value.scale() - 1;
        if (exponent > MAX_DECIMAL_EXPONENT || exponent < MIN_DECIMAL_EXPONENT) {
            throw new InvalidJsonException();
        }
        return number + "d";
    }

    @NotNull
    private Placeholder resolve(String expression) {
        return resolver.apply(expression).orElseThrow(InvalidJsonException::new);
    }

    private void skipWhitespace() {
        while (position < text.length() && Character.isWhitespace(text.charAt(position))) {
            position++;
        }
    }

    private void expect(char expected) {
        if (peek() != expected) {
            throw new InvalidJsonException();
        }
        position++;
    }

    private char peek() {
        if (position >= text.length()) {
            throw new InvalidJsonException();
        }
        return text.charAt(position);
    }

    private static final class InvalidJsonException extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }
}
