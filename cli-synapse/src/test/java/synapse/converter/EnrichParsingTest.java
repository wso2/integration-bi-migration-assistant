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
package synapse.converter;

import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.w3c.dom.Element;
import org.xml.sax.InputSource;
import synapse.converter.bir.mediators.enrich.EnrichPath;
import synapse.converter.bir.mediators.enrich.InlineJson;
import synapse.converter.bir.mediators.enrich.InlineJson.Placeholder;
import synapse.reader.SynapseModelGenerator;

import java.io.StringReader;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import javax.xml.parsers.DocumentBuilderFactory;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertThrows;
import static org.testng.Assert.assertTrue;

/**
 * Verifies how the paths and inline JSON of an enrich mediator are parsed.
 */
public class EnrichParsingTest {

    private static final Map<String, String> NAMESPACES = Map.of("o", "urn:orders");

    @DataProvider
    public Object[][] jsonPaths() {
        return new Object[][]{
                {"$", "[]"},
                {"$.", "[]"},
                {"$.a.b", "[\"a\", \"b\"]"},
                {"a.b", "[\"a\", \"b\"]"},
                {"$.a[0].b-c", "[\"a\", 0, \"b-c\"]"},
                {"$['x y'][\"z\"]", "[\"x y\", \"z\"]"},
                {"$.a[*].b", "[\"a\", \"*\", \"b\"]"},
                {" $.a ", "[\"a\"]"},
        };
    }

    @Test(dataProvider = "jsonPaths")
    public void parsesJsonPath(String path, String expected) {
        assertEquals(EnrichPath.parseJson(path).orElseThrow().toBallerina(), expected);
    }

    @DataProvider
    public Object[][] unsupportedJsonPaths() {
        return new Object[][]{{"$..a"}, {"$.a[-1]"}, {"$.a[?(@.b==1)]"}, {"$.a[0,1]"}, {"$.a[1:2]"}, {"$.a."},
                {"$.a.length()"}, {"$.{$ctx:a}"}, {"$['*']"}, {""}};
    }

    @Test(dataProvider = "unsupportedJsonPaths")
    public void rejectsJsonPath(String path) {
        assertTrue(EnrichPath.parseJson(path).isEmpty(), path);
    }

    @DataProvider
    public Object[][] xmlPaths() {
        return new Object[][]{
                {"//a/b", "[\"//a\", \"b\"]"},
                {"//o:a", "[\"//{urn:orders}a\"]"},
                {"$body/*", "[\"*\"]"},
                {"$body/a/@id", "[\"a\"]"},
                {"//a/text()", "[\"//a\"]"},
        };
    }

    @Test(dataProvider = "xmlPaths")
    public void parsesXmlPath(String path, String expected) {
        assertEquals(EnrichPath.parseXml(path, NAMESPACES).orElseThrow().toBallerina(), expected);
    }

    @DataProvider
    public Object[][] unsupportedXmlPaths() {
        return new Object[][]{{"//a[1]"}, {"//x:a"}, {"/a/b"}, {"//a//b"}, {"//text()"}, {"//a/.."}, {"count(//a)"},
                {"$body"}, {""}};
    }

    @Test(dataProvider = "unsupportedXmlPaths")
    public void rejectsXmlPath(String path) {
        assertTrue(EnrichPath.parseXml(path, NAMESPACES).isEmpty(), path);
    }

    @DataProvider
    public Object[][] inlineJson() {
        return new Object[][]{
                {"{\"a\": [1, -2.5, true, null, {}], \"b\": []}", "{\"a\": [1, -2.5, true, null, {}], \"b\": []}"},
                {"\"a\\/b \\u0041\\n\"", "\"a/b A\\n\""},
                {"{\"x\": 1, \"y\": 2, \"\\u0078\": 3}", "{\"x\": 3, \"y\": 2}"},
                {"[12345678901234567890, 1e400, 1e-400, 0e400]", "[12345678901234567890d, 1e400d, 1e-400d, 0e400]"},
                {"DONE", "\"DONE\""},
                {"two words", "\"two words\""},
                {"{\"a\": {x}, \"b\": \"{x}\"}", "{\"a\": json(x), \"b\": text(x)}"},
                {"\"a`{x}$\"", "string `a${\"`\"}${text(x)}${\"$\"}`"},
        };
    }

    @Test(dataProvider = "inlineJson")
    public void translatesInlineJson(String text, String expected) {
        assertEquals(InlineJson.parse(text, EnrichParsingTest::placeholder).orElseThrow().expression(), expected);
    }

    @DataProvider
    public Object[][] invalidInlineJson() {
        return new Object[][]{{"{a: 1}"}, {"{'a': 1}"}, {"{\"a\": 1,}"}, {"[1 2]"}, {"{\"a\": {unknown}}"},
                {"{\"a\": 01}"}, {"\"open"}, {"\"\\u+041\""}, {"[1e7000]"}, {"1e7000"}, {"[1e99999999999]"}};
    }

    @Test(dataProvider = "invalidInlineJson")
    public void rejectsInlineJson(String text) {
        assertTrue(InlineJson.parse(text, EnrichParsingTest::placeholder).isEmpty(), text);
    }

    private static Optional<Placeholder> placeholder(String expression) {
        return "x".equals(expression) ? Optional.of(new Placeholder("json(x)", "text(x)")) : Optional.empty();
    }

    @Test
    public void rejectsEnrichWithoutSourceOrTarget() {
        for (String child : List.of("<source type=\"body\"/>", "<target type=\"body\"/>")) {
            assertThrows(IllegalArgumentException.class, () -> SynapseModelGenerator.generateModel(
                    parseXml("<sequence name=\"s\"><enrich>" + child + "</enrich></sequence>")));
        }
    }

    private static Element parseXml(String xml) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        return factory.newDocumentBuilder().parse(new InputSource(new StringReader(xml))).getDocumentElement();
    }
}
