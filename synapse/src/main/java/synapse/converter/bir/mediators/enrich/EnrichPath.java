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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * A location in the message that an enrich source or target names, restricted to the forms the generated
 * helpers can walk. Anything else parses to {@link Optional#empty()}.
 */
public sealed interface EnrichPath {

    String WILDCARD = "*";

    // steps holds String field names, Integer indexes and WILDCARD. Empty steps is the whole payload.
    record JsonPath(List<Object> steps) implements EnrichPath {

        public JsonPath {
            steps = List.copyOf(steps);
        }

        public boolean hasWildcard() {
            return steps.contains(WILDCARD);
        }

        @NotNull
        public JsonPath parent() {
            assert !steps.isEmpty() : "the root path has no parent";
            return new JsonPath(steps.subList(0, steps.size() - 1));
        }

        @NotNull
        public Object last() {
            assert !steps.isEmpty() : "the root path has no last step";
            return steps.get(steps.size() - 1);
        }

        @NotNull
        public String toBallerina() {
            return steps.stream()
                    .map(step -> step instanceof String name ? BallerinaText.quote(name) : step.toString())
                    .collect(Collectors.joining(", ", "[", "]"));
        }
    }

    // steps are element names, '{uri}local' when namespaced; the first has a '//' prefix when it matches at
    // any depth. A step of '*' matches any element.
    record XmlPath(List<String> steps, Leaf leaf, String attribute) implements EnrichPath {

        public enum Leaf {
            ELEMENT, TEXT, ATTRIBUTE
        }

        public XmlPath {
            steps = List.copyOf(steps);
        }

        @NotNull
        public String toBallerina() {
            return steps.stream().map(BallerinaText::quote).collect(Collectors.joining(", ", "[", "]"));
        }
    }

    Pattern JSON_STEP = Pattern.compile(
            "\\.(?<field>[A-Za-z_$][\\w$-]*)|\\['(?<quoted>[^'\\\\]+)']|\\[\"(?<double>[^\"\\\\]+)\"]"
                    + "|\\[(?<index>\\d{1,9})]|\\[(?<wild>\\*)]|\\.(?<dotwild>\\*)");
    String XML_NAME = "[A-Za-z_][\\w.-]*";
    Pattern XML_STEP = Pattern.compile("(?:(?<prefix>" + XML_NAME + "):)?(?<name>" + XML_NAME + ")|(?<any>\\*)");
    Pattern XML_ATTRIBUTE = Pattern.compile("@(?<name>" + XML_NAME + ")");

    // MI accepts a path with no leading '$', and treats '$.' as '$'.
    @NotNull
    static Optional<JsonPath> parseJson(String raw) {
        String path = raw.trim();
        if (path.equals("$") || path.equals("$.")) {
            return Optional.of(new JsonPath(List.of()));
        }
        String rest = path.startsWith("$") ? path.substring(1) : "." + path;
        List<Object> steps = new ArrayList<>();
        Matcher matcher = JSON_STEP.matcher(rest);
        int position = 0;
        while (position < rest.length()) {
            if (!matcher.find(position) || matcher.start() != position) {
                return Optional.empty();
            }
            String name = firstNonNull(matcher.group("field"), matcher.group("quoted"), matcher.group("double"));
            if (WILDCARD.equals(name)) {
                return Optional.empty();
            }
            if (name != null) {
                steps.add(name);
            } else if (matcher.group("index") != null) {
                steps.add(Integer.valueOf(matcher.group("index")));
            } else {
                steps.add(WILDCARD);
            }
            position = matcher.end();
        }
        return Optional.of(new JsonPath(steps));
    }

    private static String firstNonNull(String... candidates) {
        for (String candidate : candidates) {
            if (candidate != null) {
                return candidate;
            }
        }
        return null;
    }

    @NotNull
    static Optional<XmlPath> parseXml(String raw, Map<String, String> namespaces) {
        String path = raw.trim();
        String prefix;
        if (path.startsWith("//")) {
            prefix = "//";
            path = path.substring(2);
        } else if (path.startsWith("$body/")) {
            prefix = "";
            path = path.substring("$body/".length());
        } else {
            return Optional.empty();
        }

        List<String> parts = new ArrayList<>(List.of(path.split("/", -1)));
        XmlPath.Leaf leaf = XmlPath.Leaf.ELEMENT;
        String attribute = "";
        Matcher attributeMatcher = XML_ATTRIBUTE.matcher(parts.get(parts.size() - 1));
        if (parts.get(parts.size() - 1).equals("text()")) {
            leaf = XmlPath.Leaf.TEXT;
            parts.remove(parts.size() - 1);
        } else if (attributeMatcher.matches()) {
            leaf = XmlPath.Leaf.ATTRIBUTE;
            attribute = attributeMatcher.group("name");
            parts.remove(parts.size() - 1);
        }
        List<String> steps = new ArrayList<>();
        for (String part : parts) {
            Optional<String> step = xmlStep(part, namespaces);
            if (step.isEmpty()) {
                return Optional.empty();
            }
            steps.add(steps.isEmpty() ? prefix + step.get() : step.get());
        }
        return steps.isEmpty() ? Optional.empty() : Optional.of(new XmlPath(steps, leaf, attribute));
    }

    @NotNull
    private static Optional<String> xmlStep(String part, Map<String, String> namespaces) {
        Matcher matcher = XML_STEP.matcher(part);
        if (!matcher.matches()) {
            return Optional.empty();
        }
        if (matcher.group("any") != null) {
            return Optional.of(WILDCARD);
        }
        String name = matcher.group("name");
        String prefix = matcher.group("prefix");
        if (prefix == null) {
            return Optional.of(name);
        }
        return Optional.ofNullable(namespaces.get(prefix)).map(uri -> "{" + uri + "}" + name);
    }
}
