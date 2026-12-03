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

public class RequiredHeaderPresenceTest {

    private static final Path SPEC_PROJECT = Path.of("src/test/resources/mule/v4/projects/apiKitSpecProject");

    private Path workDir;
    private String mainBal;

    @BeforeClass
    public void migrateWithRequiredHeaderOnUnimplementedOperation() throws IOException {
        workDir = Files.createTempDirectory("required-header-presence-test");
        Path project = workDir.resolve("apiKitSpecProject");
        try (Stream<Path> sources = Files.walk(SPEC_PROJECT)) {
            for (Path source : sources.toList()) {
                Path relative = SPEC_PROJECT.relativize(source);
                if (!relative.getName(0).toString().endsWith("_ballerina")) {
                    Files.copy(source, project.resolve(relative.toString()));
                }
            }
        }
        Path spec = project.resolve("src/main/resources/api/orders-api.raml");
        Files.writeString(spec, Files.readString(spec).replaceFirst("(?m)^/orders:(\\R)  get:(\\R)",
                "/orders:$1  get:$2    headers:$2      client-id: string$2"));

        Path outputDir = workDir.resolve("output");
        migrateAndExportMuleSource(project.toString(), outputDir.toString(), null, null, 4, false, false, false,
                false);
        try (Stream<Path> files = Files.walk(outputDir)) {
            mainBal = Files.readString(files.filter(file -> file.getFileName().toString().equals("main.bal"))
                    .findFirst().orElseThrow());
        }
    }

    @AfterClass
    public void cleanUp() throws IOException {
        try (Stream<Path> paths = Files.walk(workDir)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        }
    }

    @Test
    public void testChecksHeaderBeforeAnsweringNotImplemented() {
        int resource = indexOf("resource function get api/orders(string? status, "
                + "@http:Header {name: \"client-id\"} string? clientId, http:Request request) returns error {");
        int check = indexOf("if !request.hasHeader(\"client-id\") {");
        int bindingError = indexOf(
                "return error HeaderBindingBadRequestError(\"no header value found for 'client-id'\");");
        int notImplemented = mainBal.indexOf("return error APIKIT__NOT_IMPLEMENTED(", resource);
        Assert.assertTrue(resource < check && check < bindingError && bindingError < notImplemented, mainBal);
    }

    private int indexOf(String expected) {
        int index = mainBal.indexOf(expected);
        Assert.assertTrue(index >= 0, "Missing: " + expected + "\nin:\n" + mainBal);
        return index;
    }
}
