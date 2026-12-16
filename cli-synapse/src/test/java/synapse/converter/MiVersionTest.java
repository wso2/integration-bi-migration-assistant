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

import org.testng.Assert;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import synapse.converter.MiVersionResolver.Resolution;
import synapse.reader.SynapseConfigReader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/**
 * Covers how the MI version is parsed and chosen.
 */
public class MiVersionTest {

    @DataProvider
    public Object[][] versions() {
        return new Object[][]{
                {"4.2.0", "4.2.0"}, {"4.2", "4.2.0"}, {" 4.4.0 ", "4.4.0"}, {"4.2.0.133", "4.2.0"},
                {"4.3.0-SNAPSHOT", "4.3.0"}, {"4.10.1", "4.10.1"}};
    }

    @Test(dataProvider = "versions")
    public void testParse(String text, String expected) {
        Assert.assertEquals(MiVersion.parse(text).orElseThrow().toString(), expected);
    }

    @DataProvider
    public Object[][] invalidVersions() {
        return new Object[][]{{""}, {"4"}, {"latest"}, {"v4.2.0"}, {"4.x"}, {"${mi.version}"}, {"99999999999.1"}};
    }

    @Test(dataProvider = "invalidVersions")
    public void testParseInvalid(String text) {
        Assert.assertTrue(MiVersion.parse(text).isEmpty(), text);
    }

    @Test
    public void testVersionsCompareNumerically() {
        Assert.assertTrue(new MiVersion(4, 10, 0).compareTo(new MiVersion(4, 9, 9)) > 0);
        Assert.assertTrue(new MiVersion(4, 2, 0).compareTo(new MiVersion(4, 3, 0)) < 0);
        Assert.assertEquals(new MiVersion(4, 2, 0).compareTo(MiVersion.DEFAULT), 0);
    }

    @Test
    public void testResolutionOrder() throws IOException {
        Path project = Files.createTempDirectory("mi-version-test");
        try {
            Path api = Files.createDirectories(project.resolve("module/src")).resolve("api.xml");
            Assert.assertEquals(MiVersionResolver.resolve(Optional.empty(), api),
                    new Resolution(MiVersion.DEFAULT, true));

            Files.writeString(project.resolve("pom.xml"), pom("4.6.0"));
            Files.writeString(project.resolve("module/pom.xml"), "<project/>");
            Assert.assertEquals(MiVersionResolver.resolve(Optional.empty(), api),
                    new Resolution(new MiVersion(4, 6, 0), false), "a pom without the property is passed over");

            Files.writeString(project.resolve("module/pom.xml"), pom("4.3.0"));
            Assert.assertEquals(MiVersionResolver.resolve(Optional.empty(), api),
                    new Resolution(new MiVersion(4, 3, 0), false), "the nearest pom wins");

            Files.writeString(project.resolve("module/pom.xml"), "not xml");
            Assert.assertEquals(MiVersionResolver.resolve(Optional.empty(), api),
                    new Resolution(new MiVersion(4, 6, 0), false), "an unreadable pom is passed over");

            Assert.assertEquals(MiVersionResolver.resolve(Optional.of(new MiVersion(4, 7, 0)), api),
                    new Resolution(new MiVersion(4, 7, 0), false), "a given version wins");
        } finally {
            TestUtils.deleteDirectory(project);
        }
    }

    @Test
    public void testPomIsNotCollectedAsArtifact() throws IOException {
        Path project = Files.createTempDirectory("mi-version-test");
        try {
            Files.writeString(project.resolve("pom.xml"), pom("4.2.0"));
            Path api = Files.writeString(project.resolve("api.xml"), "<api/>");
            Assert.assertEquals(SynapseConfigReader.collectArtifactFiles(project.toString()), List.of(api.toFile()));
        } finally {
            TestUtils.deleteDirectory(project);
        }
    }

    private static String pom(String version) {
        return "<project xmlns=\"http://maven.apache.org/POM/4.0.0\"><properties><project.runtime.version>" + version
                + "</project.runtime.version></properties></project>";
    }
}
