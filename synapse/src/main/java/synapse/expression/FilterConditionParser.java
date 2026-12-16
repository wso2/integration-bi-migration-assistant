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
package synapse.expression;

import org.jetbrains.annotations.NotNull;

import java.util.Optional;

/**
 * Parses the XPath 1.0 subset a {@code <filter xpath="...">} condition is converted from:
 * <pre>
 * cond  := and ('or' and)*
 * and   := unary ('and' unary)*
 * unary := 'not(' cond ')' | 'boolean(' operand ')' | '(' cond ')' | 'true()' | 'false()'
 *        | operand (('=' | '!=') stringLiteral)?
 * </pre>
 * Operands are kept raw for {@link SynapseExpressionParser}. Anything outside the subset (numeric
 * literals, relational operators, other functions) yields {@link Optional#empty()}.
 */
public final class FilterConditionParser {

    public sealed interface Condition {

        // operand = 'literal' (equals) or operand != 'literal'.
        record Compare(String operand, boolean equals, String literal) implements Condition {
            public Compare {
                assert operand != null && literal != null : "operand and literal must not be null";
            }
        }

        // A bare operand or boolean(operand): XPath truthiness, i.e. a non-empty string value.
        record Truthy(String operand) implements Condition {
            public Truthy {
                assert operand != null : "operand must not be null";
            }
        }

        record Constant(boolean value) implements Condition {
        }

        record Not(Condition condition) implements Condition {
            public Not {
                assert condition != null : "condition must not be null";
            }
        }

        record Binary(Condition left, boolean and, Condition right) implements Condition {
            public Binary {
                assert left != null && right != null : "operands must not be null";
            }
        }
    }

    private final String text;
    private int pos;

    private FilterConditionParser(String text) {
        this.text = text;
    }

    @NotNull
    public static Optional<Condition> parse(String xpath) {
        assert xpath != null : "xpath must not be null";
        FilterConditionParser parser = new FilterConditionParser(xpath);
        Optional<Condition> condition = parser.parseOr();
        parser.skipWhitespace();
        return parser.pos == parser.text.length() ? condition : Optional.empty();
    }

    @NotNull
    private Optional<Condition> parseOr() {
        Optional<Condition> left = parseAnd();
        while (left.isPresent() && consumeKeyword("or")) {
            Optional<Condition> right = parseAnd();
            if (right.isEmpty()) {
                return Optional.empty();
            }
            left = Optional.of(new Condition.Binary(left.get(), false, right.get()));
        }
        return left;
    }

    @NotNull
    private Optional<Condition> parseAnd() {
        Optional<Condition> left = parseUnary();
        while (left.isPresent() && consumeKeyword("and")) {
            Optional<Condition> right = parseUnary();
            if (right.isEmpty()) {
                return Optional.empty();
            }
            left = Optional.of(new Condition.Binary(left.get(), true, right.get()));
        }
        return left;
    }

    @NotNull
    private Optional<Condition> parseUnary() {
        skipWhitespace();
        if (consume("not(")) {
            return parseOr().filter(inner -> consumeClosing()).map(Condition.Not::new);
        }
        if (consume("boolean(")) {
            return parseOperand().filter(operand -> consumeClosing()).map(Condition.Truthy::new);
        }
        if (consume("true()")) {
            return Optional.of(new Condition.Constant(true));
        }
        if (consume("false()")) {
            return Optional.of(new Condition.Constant(false));
        }
        if (consume("(")) {
            return parseOr().filter(inner -> consumeClosing());
        }
        Optional<String> operand = parseOperand();
        if (operand.isEmpty()) {
            return Optional.empty();
        }
        skipWhitespace();
        if (consume("!=")) {
            return parseStringLiteral().map(literal -> new Condition.Compare(operand.get(), false, literal));
        }
        if (consume("=")) {
            return parseStringLiteral().map(literal -> new Condition.Compare(operand.get(), true, literal));
        }
        return Optional.of(new Condition.Truthy(operand.get()));
    }

    // Scans to the next top-level whitespace, comparison or closing parenthesis, keeping quoted text,
    // predicates and call arguments (e.g. //a[b='c'], get-property('x')) intact. A top-level union or
    // addition would otherwise be read as part of a property name.
    @NotNull
    private Optional<String> parseOperand() {
        skipWhitespace();
        int start = pos;
        int depth = 0;
        char quote = 0;
        while (pos < text.length()) {
            char c = text.charAt(pos);
            if (quote != 0) {
                quote = c == quote ? 0 : quote;
            } else if (c == '\'' || c == '"') {
                quote = c;
            } else if (c == '(' || c == '[') {
                depth++;
            } else if ((c == ')' || c == ']') && depth > 0) {
                depth--;
            } else if (depth == 0 && isOperandTerminator(c)) {
                break;
            } else if (depth == 0 && (c == '|' || c == '+')) {
                return Optional.empty();
            }
            pos++;
        }
        if (quote != 0 || depth != 0 || pos == start) {
            return Optional.empty();
        }
        char first = text.charAt(start);
        return first == '\'' || first == '"' || Character.isDigit(first) || first == '-' ? Optional.empty()
                : Optional.of(text.substring(start, pos));
    }

    private static boolean isOperandTerminator(char c) {
        return Character.isWhitespace(c) || c == '=' || c == '!' || c == '<' || c == '>' || c == ')';
    }

    @NotNull
    private Optional<String> parseStringLiteral() {
        skipWhitespace();
        if (pos >= text.length()) {
            return Optional.empty();
        }
        char quote = text.charAt(pos);
        if (quote != '\'' && quote != '"') {
            return Optional.empty();
        }
        int end = text.indexOf(quote, pos + 1);
        if (end < 0) {
            return Optional.empty();
        }
        String literal = text.substring(pos + 1, end);
        pos = end + 1;
        return Optional.of(literal);
    }

    private boolean consumeKeyword(String keyword) {
        skipWhitespace();
        int end = pos + keyword.length();
        if (end < text.length() && (Character.isWhitespace(text.charAt(end)) || text.charAt(end) == '(')
                && text.startsWith(keyword, pos)) {
            pos = end;
            return true;
        }
        return false;
    }

    private boolean consumeClosing() {
        skipWhitespace();
        return consume(")");
    }

    private boolean consume(String token) {
        if (text.startsWith(token, pos)) {
            pos += token.length();
            return true;
        }
        return false;
    }

    private void skipWhitespace() {
        while (pos < text.length() && Character.isWhitespace(text.charAt(pos))) {
            pos++;
        }
    }
}
