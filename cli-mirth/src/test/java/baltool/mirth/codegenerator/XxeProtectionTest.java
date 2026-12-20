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
package baltool.mirth.codegenerator;

import common.XmlUtils;
import org.testng.annotations.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;

/**
 * Tests that the Mirth channel file is parsed without resolving what the document points at.
 * <p>
 * The channel file is input from outside the migrator. The parser validates it and discards the document, so the
 * impact here is the outbound request for the DTD or entity the document names and the entity expansion it allows,
 * not a disclosure of the resolved text.
 *
 * @since 1.0.2
 */
public class XxeProtectionTest {

    private static final String ENTITY_PAYLOAD = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE channel [
              <!ENTITY xxe SYSTEM "file://%s">
            ]>
            <channel>
              <value>&xxe;</value>
            </channel>
            """;

    private static final String DOCTYPE_PAYLOAD = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE channel SYSTEM "https://example.invalid/channel.dtd">
            <channel>
              <value>localhost</value>
            </channel>
            """;

    @Test
    public void testExternalEntityIsNotResolved() throws Exception {

        Path secret = Files.createTempFile("mirth-xxe-secret", ".txt");
        try {
            Files.writeString(secret, "TOP-SECRET");
            var root = XmlUtils.parseString(ENTITY_PAYLOAD.formatted(secret.toAbsolutePath()));
            String value = root.getElementsByTagName("value").item(0).getTextContent();
            assertFalse(value.contains("TOP-SECRET"), "the parser resolved an external entity: " + value);
            assertEquals(value, "");
        } finally {
            Files.deleteIfExists(secret);
        }
    }

    @Test
    public void testDoctypeWithExternalDtdStillParses() throws Exception {

        var root = XmlUtils.parseString(DOCTYPE_PAYLOAD);
        assertEquals(root.getElementsByTagName("value").item(0).getTextContent(), "localhost",
                "a channel file that declares a DOCTYPE must still parse");
    }
}
