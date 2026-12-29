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
 *  KIND, either express or implied. See the License for the
 *  specific language governing permissions and limitations
 *  under the License.
 */
package mule.v4;

import org.testng.Assert;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.stream.Stream;

import static mule.MuleMigrator.migrateAndExportMuleSource;

public class ApiKitMediaTypeTest {

    private static final String RAML = """
            #%RAML 1.0
            title: Orders API
            mediaType: application/json
            /orders:
              get:
              /search:
                post:
              /bulk:
                post:
                  body:
                    text/*:
              /{id}:
                post:
                  body:
                    type: object
            /{tenant}:
              /orders/{id}:
                post:
                  body:
                    application/xml:
              /{kind}/bulk:
                post:
                  body:
                    text/csv:
            """;

    private static final String MAIN_XML = """
            <?xml version="1.0" encoding="UTF-8"?>
            <mule xmlns="http://www.mulesoft.org/schema/mule/core"
                  xmlns:http="http://www.mulesoft.org/schema/mule/http"
                  xmlns:apikit="http://www.mulesoft.org/schema/mule/apikit">
                <http:listener-config name="listener-config" host="0.0.0.0" port="8081"/>
                <apikit:config name="api-config" api="api.raml"/>
                <flow name="api-main">
                    <http:listener config-ref="listener-config" path="/api/*"/>
                    <apikit:router config-ref="api-config"/>
                </flow>
            </mule>
            """;

    private Path projectDir;
    private Path outputDir;
    private String mainBal;
    private String functionsBal;

    @BeforeClass
    public void migrate() throws IOException {
        projectDir = Files.createTempDirectory("apiKitMediaTypeProject");
        Files.writeString(projectDir.resolve("mule-artifact.json"), "{\"minMuleVersion\": \"4.8.0\"}");
        Files.createDirectories(projectDir.resolve("src/main/mule"));
        Files.writeString(projectDir.resolve("src/main/mule/main.xml"), MAIN_XML);
        Files.createDirectories(projectDir.resolve("src/main/resources"));
        Files.writeString(projectDir.resolve("src/main/resources/api.raml"), RAML);
        outputDir = Files.createTempDirectory("apiKitMediaTypeProject-output");
        migrateAndExportMuleSource(projectDir.toString(), outputDir.toString(), null, null, 4, false, false, false,
                false);
        mainBal = readGenerated("main.bal");
        functionsBal = readGenerated("functions.bal");
    }

    @AfterClass
    public void cleanUp() throws IOException {
        deleteRecursively(projectDir);
        deleteRecursively(outputDir);
    }

    @Test
    public void testLiteralRoutesPrecedeParamRoutes() {
        assertBefore(branch("POST", "\"api\", \"orders\", \"search\""), branch("POST", "\"api\", \"orders\", \"*\""));
        assertBefore(branch("POST", "\"api\", \"orders\", \"bulk\""), branch("POST", "\"api\", \"orders\", \"*\""));
        assertBefore(branch("POST", "\"api\", \"*\", \"orders\", \"*\""),
                branch("POST", "\"api\", \"*\", \"*\", \"bulk\""));
    }

    @Test
    public void testUncheckedRoutesAreNotGivenMediaTypes() {
        Assert.assertTrue(mainBal.contains("// The API spec declares no media type to check for this operation"),
                mainBal);
        Assert.assertFalse(mainBal.contains("\"text/*\""), mainBal);
        Assert.assertFalse(mainBal.contains("request.method == \"GET\""), mainBal);
    }

    @Test
    public void testRequestWithoutContentTypeIsNotChecked() {
        Assert.assertTrue(functionsBal.contains("if contentType == \"\" {"), functionsBal);
    }

    private static String branch(String method, String template) {
        return "if request.method == \"%s\" && matchesSpecPath(path, [%s]) {".formatted(method, template);
    }

    private void assertBefore(String first, String second) {
        int firstIndex = mainBal.indexOf(first);
        Assert.assertTrue(firstIndex >= 0, "Missing: " + first + "\nin:\n" + mainBal);
        Assert.assertTrue(firstIndex < mainBal.indexOf(second), "Not before: " + second + "\nin:\n" + mainBal);
    }

    private String readGenerated(String fileName) throws IOException {
        try (Stream<Path> files = Files.walk(outputDir)) {
            return Files.readString(files.filter(file -> file.getFileName().toString().equals(fileName))
                    .findFirst().orElseThrow());
        }
    }

    private static void deleteRecursively(Path dir) throws IOException {
        try (Stream<Path> paths = Files.walk(dir)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        }
    }
}
