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
package synapse.reader;

import org.jetbrains.annotations.NotNull;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import synapse.converter.TestUtils;
import synapse.model.Synapse.Endpoint;
import synapse.model.Synapse.EndpointAuth.BasicAuth;
import synapse.model.Synapse.EndpointLeaf.HttpLeaf;
import synapse.model.Synapse.EndpointTimeout;
import synapse.model.Synapse.SynapseNode;
import synapse.model.Synapse.UnsupportedArtifact;
import synapse.model.Synapse.UnsupportedPart;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

/**
 * Verifies that {@link SynapseConfigReader#collectArtifactFiles} recurses sub-folders for {@code .xml}
 * artifacts while skipping the {@code artifact.xml} CAR/Micro Integrator project descriptor, and how
 * {@link SynapseConfigReader#parse} reads {@code <endpoint>} artifacts.
 */
public class SynapseConfigReaderTest {

    @Test
    public void ignoresArtifactDescriptorWhileCollecting() throws IOException {
        Path project = Files.createTempDirectory("synapse-collect-test");
        try {
            Files.writeString(project.resolve("api.xml"), "<api/>");
            Files.writeString(project.resolve("artifact.xml"), "<artifacts/>");
            Path nested = Files.createDirectories(project.resolve("sub"));
            Files.writeString(nested.resolve("sequence.xml"), "<sequence/>");
            // Case-insensitive: an upper-cased descriptor is skipped too.
            Files.writeString(nested.resolve("ARTIFACT.XML"), "<artifacts/>");

            List<File> collected = SynapseConfigReader.collectArtifactFiles(project.toString());
            List<String> names = collected.stream().map(File::getName).toList();

            assertTrue(names.contains("api.xml"), "expected api.xml to be collected");
            assertTrue(names.contains("sequence.xml"), "expected nested sequence.xml to be collected");
            assertFalse(names.contains("artifact.xml"), "artifact.xml descriptor must be skipped");
            assertFalse(names.contains("ARTIFACT.XML"), "artifact.xml descriptor must be skipped case-insensitively");
            assertEquals(collected.size(), 2, "only the two real artifacts should be collected");
        } finally {
            TestUtils.deleteDirectory(project);
        }
    }

    @Test
    public void readsHttpEndpoint() throws IOException {
        List<SynapseNode> nodes = parseArtifact("""
                <endpoint name="OrderEP" xmlns="http://ws.apache.org/ns/synapse">
                    <http method="post" uri-template="http://localhost:9000/orders/{uri.var.id}" trace="enable">
                        <timeout><duration>2000</duration><responseAction>fault</responseAction></timeout>
                        <authentication><basicAuth><username>u</username><password>p</password></basicAuth>
                        </authentication>
                        <retryConfig/>
                    </http>
                    <description>orders</description>
                </endpoint>""");

        Endpoint endpoint = (Endpoint) nodes.getFirst();
        assertEquals(endpoint.name(), "OrderEP");
        assertEquals(endpoint.leaf(), new HttpLeaf("http://localhost:9000/orders/{uri.var.id}", "post",
                Optional.of(new BasicAuth("u", "p"))));
        assertEquals(endpoint.timeout().orElseThrow(), new EndpointTimeout("2000", "fault"));
        assertEquals(endpoint.unsupportedParts(), List.of(
                new UnsupportedPart("http", "<http> attribute trace=\"enable\"", "trace=\"enable\""),
                new UnsupportedPart("retryConfig", "<retryConfig>",
                        "<retryConfig xmlns=\"http://ws.apache.org/ns/synapse\"/>")));
    }

    @DataProvider
    @NotNull
    public Object[][] otherEndpointKinds() {
        return new Object[][]{
                {"<endpoint name=\"OtherEP\" xmlns=\"http://ws.apache.org/ns/synapse\">"
                        + "<address uri=\"http://localhost:9000/address\"/></endpoint>"},
                {"<endpoint name=\"OtherEP\" key=\"RealEP\" xmlns=\"http://ws.apache.org/ns/synapse\">"
                        + "<http uri-template=\"http://localhost:9000/x\"/></endpoint>"},
                {"<endpoint name=\"OtherEP\" template=\"EpTemplate\" uri=\"http://localhost:9000/x\""
                        + " xmlns=\"http://ws.apache.org/ns/synapse\"><http uri-template=\"http://localhost:9000/x\"/>"
                        + "</endpoint>"},
                {"<endpoint name=\"OtherEP\" xmlns=\"http://ws.apache.org/ns/synapse\">"
                        + "<http uri-template=\"http://localhost:9000/x\"/><address uri=\"http://localhost:9000/a\"/>"
                        + "</endpoint>"}
        };
    }

    // Synapse's EndpointFactory decides on key, key-expression, template and the earlier leaves before <http>.
    @Test(dataProvider = "otherEndpointKinds")
    public void readsOtherEndpointsAsUnsupported(String xml) throws IOException {
        UnsupportedArtifact artifact = (UnsupportedArtifact) parseArtifact(xml).getFirst();
        assertEquals(artifact.tag(), "endpoint");
        assertEquals(artifact.name(), "OtherEP");
    }

    @Test(expectedExceptions = IllegalArgumentException.class, expectedExceptionsMessageRegExp = ".*'name'.*")
    public void rejectsUnnamedEndpoint() throws IOException {
        parseArtifact("""
                <endpoint xmlns="http://ws.apache.org/ns/synapse">
                    <http uri-template="http://localhost:9000/x"/>
                </endpoint>""");
    }

    @Test(expectedExceptions = IllegalArgumentException.class,
            expectedExceptionsMessageRegExp = ".*'uri-template'.*")
    public void rejectsMissingUriTemplate() throws IOException {
        parseArtifact("""
                <endpoint name="NoUriEP" xmlns="http://ws.apache.org/ns/synapse">
                    <http method="get"/>
                </endpoint>""");
    }

    @NotNull
    private static List<SynapseNode> parseArtifact(String xml) throws IOException {
        Path artifact = Files.createTempFile("synapse-endpoint-test", ".xml");
        try {
            Files.writeString(artifact, xml);
            return SynapseConfigReader.parse(artifact.toFile());
        } finally {
            Files.delete(artifact);
        }
    }
}
