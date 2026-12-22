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
package mule.v3.reader;

import org.testng.annotations.Test;
import org.w3c.dom.Element;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;

/**
 * Tests that the Mule 3 configuration parser does not resolve what a project file points at.
 * <p>
 * A project file is input from outside the migrator. An entity that names a local file must not be read, or the
 * file's contents end up in the text the migrator converts and writes into the generated project.
 *
 * @since 1.0.2
 */
public class XxeProtectionTest {

    private static final String ENTITY_PAYLOAD = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE project [
              <!ENTITY xxe SYSTEM "file://%s">
            ]>
            <project>
              <value>&xxe;</value>
            </project>
            """;

    private static final String DOCTYPE_PAYLOAD = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE project SYSTEM "https://example.invalid/project.dtd">
            <project>
              <value>localhost</value>
            </project>
            """;

    @Test
    public void testExternalEntityIsNotResolved() throws Exception {
        Path secret = Files.createTempFile("mule-v3-xxe-secret", ".txt");
        Path project = Files.createTempFile("mule-v3-xxe-project", ".xml");
        try {
            Files.writeString(secret, "TOP-SECRET");
            Files.writeString(project, ENTITY_PAYLOAD.formatted(secret.toAbsolutePath()));
            Element root = MuleConfigReader.parseMuleXMLConfigurationFile(project.toString());
            String value = root.getElementsByTagName("value").item(0).getTextContent();
            assertFalse(value.contains("TOP-SECRET"), "the parser resolved an external entity: " + value);
            assertEquals(value, "");
        } finally {
            Files.deleteIfExists(project);
            Files.deleteIfExists(secret);
        }
    }

    @Test
    public void testDoctypeWithExternalDtdStillParses() throws Exception {
        Path project = Files.createTempFile("mule-v3-doctype-project", ".xml");
        try {
            Files.writeString(project, DOCTYPE_PAYLOAD);
            Element root = MuleConfigReader.parseMuleXMLConfigurationFile(project.toString());
            assertEquals(root.getElementsByTagName("value").item(0).getTextContent(), "localhost",
                    "a project file that declares a DOCTYPE must still parse");
        } finally {
            Files.deleteIfExists(project);
        }
    }
}
