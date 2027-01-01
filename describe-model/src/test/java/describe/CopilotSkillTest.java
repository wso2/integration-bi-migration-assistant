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
package describe;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import describe.model.DescriptionModel;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * The Copilot skill that turns a description into a document must keep up with the schema.
 */
public class CopilotSkillTest {

    private static final String SKILL_RESOURCE = "describe/copilot/describe-integration/SKILL.md";

    @Test
    public void skillNamesTheSchemaVersion() throws IOException {
        String version = "\"schemaVersion\": \"" + DescriptionModel.SCHEMA_VERSION + "\"";
        Assert.assertTrue(read(SKILL_RESOURCE).contains(version), SKILL_RESOURCE + " is not written for " + version);
    }

    // Copilot is told to leave out what the skill does not explain, so a new kind would silently vanish
    @Test
    public void skillExplainsEveryTriggerKindAndStepType() throws IOException {
        String skill = read(SKILL_RESOURCE);
        JsonNode definitions = new ObjectMapper().readTree(read(DescriptionModel.SCHEMA_RESOURCE)).get("$defs");
        List<String> missing = new ArrayList<>();
        for (String pointer : List.of("/trigger/properties/kind/enum", "/step/properties/type/enum")) {
            JsonNode values = definitions.at(pointer);
            Assert.assertTrue(values.isArray() && !values.isEmpty(), "no enum at " + pointer);
            for (JsonNode value : values) {
                if (!skill.contains("`" + value.asText() + "`")) {
                    missing.add(value.asText());
                }
            }
        }
        Assert.assertTrue(missing.isEmpty(), "not explained in " + SKILL_RESOURCE + ": " + missing);
    }

    private static String read(String resource) throws IOException {
        try (InputStream in = CopilotSkillTest.class.getClassLoader().getResourceAsStream(resource)) {
            Assert.assertNotNull(in, resource + " is not on the classpath");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
