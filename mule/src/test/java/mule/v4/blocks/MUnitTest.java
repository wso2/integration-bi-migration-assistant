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
package mule.v4.blocks;

import common.BallerinaModel.TextDocument;
import common.CodeGenerator;
import io.ballerina.compiler.syntax.tree.SyntaxTree;
import mule.common.MUnitModel.TestSuite;
import mule.common.MigrationMetrics;
import mule.common.MuleLogger;
import mule.common.MuleXMLNavigator;
import mule.v4.Constants;
import mule.v4.Context;
import mule.v4.converter.MUnitConverter;
import mule.v4.dataweave.converter.DWConstruct;
import mule.v4.reader.MUnitConfigReader;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public class MUnitTest {

    private static final Path MULE_RESOURCE_DIR = Path.of("src", "test", "resources", "mule", "v4", "blocks");
    private static final boolean UPDATE_ASSERTS = "true".equalsIgnoreCase(System.getenv("BLESS"));

    @Test
    public void testSampleMUnitConversion() {
        String xmlPath = MULE_RESOURCE_DIR.resolve("munit/sample_munit_test.xml").toString();

        MuleLogger logger = new MuleLogger(false);
        Context ctx = new Context(List.of(), List.of(), logger);

        MuleXMLNavigator navigator = new MuleXMLNavigator(
                new MigrationMetrics<DWConstruct>(), mule.v4.model.MuleXMLTag::isCompatible);
        TestSuite testSuite = MUnitConfigReader.readMUnitTestSuite(ctx, navigator, xmlPath);

        Assert.assertNotNull(testSuite);
        Assert.assertEquals(testSuite.name(), "sample-test-suite");
        Assert.assertEquals(testSuite.tests().size(), 3);
        Assert.assertTrue(testSuite.beforeSuite().isPresent());
        Assert.assertTrue(testSuite.afterSuite().isPresent());
    }

    @Test
    public void testMUnitCodeGeneration() {
        String xmlPath = MULE_RESOURCE_DIR.resolve("munit/sample_munit_test.xml").toString();

        MuleLogger logger = new MuleLogger(false);
        Context ctx = new Context(List.of(), List.of(), logger);

        MuleXMLNavigator navigator = new MuleXMLNavigator(
                new MigrationMetrics<DWConstruct>(), mule.v4.model.MuleXMLTag::isCompatible);
        TestSuite testSuite = MUnitConfigReader.readMUnitTestSuite(ctx, navigator, xmlPath);

        TextDocument testDoc = MUnitConverter.convertTestSuite(ctx, "tests/sample_munit_test.bal", testSuite);
        Assert.assertNotNull(testDoc);
        Assert.assertEquals(testDoc.documentName(), "tests/sample_munit_test.bal");
        Assert.assertFalse(testDoc.intrinsics().isEmpty());

        SyntaxTree syntaxTree = new CodeGenerator(testDoc).generateSyntaxTree();
        String balCode = syntaxTree.toSourceCode();
        Assert.assertNotNull(balCode);
        Assert.assertTrue(balCode.contains("import ballerina/test"));
        Assert.assertTrue(balCode.contains("@test:Config"));
        Assert.assertTrue(balCode.contains("test:assertEquals"));
        Assert.assertTrue(balCode.contains("test:assertFail"));

        Path expectedPath = MULE_RESOURCE_DIR.resolve("munit/sample_munit_test.bal");
        updateAssertFile(expectedPath, balCode);
        if (Files.exists(expectedPath)) {
            String expectedBalCode = readFile(expectedPath);
            Assert.assertEquals(balCode, expectedBalCode);
        }
    }

    @Test
    public void testMUnitTestWithMock() {
        String xmlPath = MULE_RESOURCE_DIR.resolve("munit/sample_munit_test.xml").toString();

        MuleLogger logger = new MuleLogger(false);
        Context ctx = new Context(List.of(), List.of(), logger);

        MuleXMLNavigator navigator = new MuleXMLNavigator(
                new MigrationMetrics<DWConstruct>(), mule.v4.model.MuleXMLTag::isCompatible);
        TestSuite testSuite = MUnitConfigReader.readMUnitTestSuite(ctx, navigator, xmlPath);

        var mockTest = testSuite.tests().stream()
                .filter(t -> t.name().equals("test-with-mock"))
                .findFirst()
                .orElseThrow();
        Assert.assertFalse(mockTest.behavior().isEmpty());
        Assert.assertFalse(mockTest.execution().isEmpty());
        Assert.assertFalse(mockTest.validation().isEmpty());

        TextDocument testDoc = MUnitConverter.convertTestSuite(ctx, "tests/sample_munit_test.bal", testSuite);
        SyntaxTree syntaxTree = new CodeGenerator(testDoc).generateSyntaxTree();
        String balCode = syntaxTree.toSourceCode();

        Assert.assertTrue(balCode.contains("TODO: MUNIT MOCK"));
        Assert.assertTrue(balCode.contains("mock-when"));
    }

    @Test
    public void testMUnitFunctionNamesAreNamedAndUnique() {
        String xmlPath = MULE_RESOURCE_DIR.resolve("munit/munit_function_names.xml").toString();

        Context ctx = new Context(List.of(), List.of(), new MuleLogger(false));
        MuleXMLNavigator navigator = new MuleXMLNavigator(
                new MigrationMetrics<DWConstruct>(), mule.v4.model.MuleXMLTag::isCompatible);
        TestSuite testSuite = MUnitConfigReader.readMUnitTestSuite(ctx, navigator, xmlPath);

        String balCode = new CodeGenerator(
                MUnitConverter.convertTestSuite(ctx, "tests/munit_function_names.bal", testSuite))
                .generateSyntaxTree().toSourceCode();

        for (String funcName : List.of("beforeSuite", "testOrder", "testOrder2", "testOrder3", "test")) {
            Assert.assertTrue(balCode.contains("function " + funcName + "() returns error?"), balCode);
        }
        Assert.assertFalse(balCode.contains("function ()"), balCode);
    }

    @Test
    public void testMUnitHttpRequestConversion() {
        String xmlPath = MULE_RESOURCE_DIR.resolve("munit/munit_http_request.xml").toString();

        Context ctx = new Context(List.of(), List.of(), new MuleLogger(false));
        ctx.projectCtx.attributes.put(Constants.HTTP_RESPONSE_REF, Constants.HTTP_RESPONSE_TYPE);
        MuleXMLNavigator navigator = new MuleXMLNavigator(
                new MigrationMetrics<DWConstruct>(), mule.v4.model.MuleXMLTag::isCompatible);
        TestSuite testSuite = MUnitConfigReader.readMUnitTestSuite(ctx, navigator, xmlPath);

        String balCode = new CodeGenerator(
                MUnitConverter.convertTestSuite(ctx, "tests/munit_http_request.bal", testSuite))
                .generateSyntaxTree().toSourceCode();

        Assert.assertTrue(balCode.contains("import ballerina/http;"), balCode);
        Assert.assertTrue(balCode.contains("Context ctx = {attributes: {}};"), balCode);
        Assert.assertTrue(balCode.contains("test:assertEquals(clientResult0.statusCode, 200);"), balCode);
        Assert.assertFalse(balCode.contains("clientResult1.statusCode"), balCode);
        Assert.assertFalse(balCode.contains("clientResult2.statusCode"), balCode);
        Assert.assertTrue(balCode.contains("test:assertEquals(ctx.payload, \"a\" + \"b\");"), balCode);
        Assert.assertTrue(balCode.contains(
                "test:assertEquals(ctx.payload.code + \"x\", {code: ctx.payload.code});"), balCode);
        Assert.assertTrue(balCode.replace("\r\n", "\n")
                .contains("function ctxOnlyInMessageTest() returns error? {\n    // Validation"), balCode);

        Path expectedPath = MULE_RESOURCE_DIR.resolve("munit/munit_http_request.bal");
        updateAssertFile(expectedPath, balCode);
        Assert.assertEquals(balCode, readFile(expectedPath));
    }

    private static void updateAssertFile(Path filePath, String newContent) {
        if (!UPDATE_ASSERTS) {
            return;
        }
        try {
            Files.writeString(filePath, newContent);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private static String readFile(Path path) {
        try {
            return Files.readString(path);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }
}


