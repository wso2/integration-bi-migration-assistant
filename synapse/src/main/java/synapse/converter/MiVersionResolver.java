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

import org.jetbrains.annotations.NotNull;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;
import synapse.reader.SynapseConfigReader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.logging.Logger;

import javax.xml.parsers.ParserConfigurationException;

/**
 * Decides which MI version a migration targets: the one given, else the one in the project's {@code pom.xml}, else
 * {@link MiVersion#DEFAULT}.
 */
final class MiVersionResolver {

    private static final String POM_FILE = "pom.xml";
    private static final String RUNTIME_VERSION_PROPERTY = "project.runtime.version";
    private static final Logger LOG = Logger.getLogger(MiVersionResolver.class.getName());

    private MiVersionResolver() {
    }

    @NotNull
    static Resolution resolve(Optional<MiVersion> given, Path source) {
        assert given != null && source != null : "given and source must not be null";
        if (given.isPresent()) {
            LOG.info("MI version: " + given.get() + " (given)");
            return new Resolution(given.get(), false);
        }
        for (Path dir = source.toAbsolutePath().normalize(); dir != null; dir = dir.getParent()) {
            Path pom = dir.resolve(POM_FILE);
            Optional<MiVersion> detected = Files.isRegularFile(pom) ? runtimeVersion(pom) : Optional.empty();
            if (detected.isPresent()) {
                LOG.info("MI version: " + detected.get() + " (from " + pom + ")");
                return new Resolution(detected.get(), false);
            }
        }
        LOG.info("MI version: " + MiVersion.DEFAULT + " (assumed; use --mi-version to set it)");
        return new Resolution(MiVersion.DEFAULT, true);
    }

    private static Optional<MiVersion> runtimeVersion(Path pom) {
        try {
            NodeList properties = SynapseConfigReader.readXMLConfigurationFile(pom.toFile())
                    .getElementsByTagNameNS("*", RUNTIME_VERSION_PROPERTY);
            return properties.getLength() == 0 ? Optional.empty()
                    : MiVersion.parse(properties.item(0).getTextContent());
        } catch (ParserConfigurationException | SAXException | IOException e) {
            LOG.warning("Could not read the MI version from " + pom + ": " + e.getMessage());
            return Optional.empty();
        }
    }

    record Resolution(MiVersion version, boolean assumed) {
    }
}
