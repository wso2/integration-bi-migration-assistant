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
package common;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;

import java.io.IOException;
import java.io.StringReader;

import org.xml.sax.InputSource;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;

/**
 * Parses the XML files of a project being migrated.
 * <p>
 * These files come from outside the migrator: a vendor export, a sample project, a repository the user checked out.
 * A parser that resolves the entities a document declares will read whatever file or URL the document names and put
 * the result where the document's text goes, which for this tool means into the generated project. Every parser here
 * therefore refuses to resolve external entities, external DTDs and XInclude, while still accepting the DOCTYPE
 * declarations that some vendor exports carry, because refusing those would stop real projects from migrating.
 *
 * @since 1.0.2
 */
public final class XmlUtils {

    private XmlUtils() {
    }

    /**
     * Returns a factory that parses a project XML file without resolving anything the document points at.
     *
     * @return a configured factory
     * @throws ParserConfigurationException if the parser does not support one of the features
     */
    public static DocumentBuilderFactory newSecureDocumentBuilderFactory() throws ParserConfigurationException {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        return factory;
    }

    /**
     * Parses a project XML file and returns its document element.
     *
     * @param uri path of the file to parse
     * @return the document element
     * @throws ParserConfigurationException if the parser cannot be configured
     * @throws SAXException                 if the document is not well formed
     * @throws IOException                  if the file cannot be read
     */
    public static Element parse(String uri) throws ParserConfigurationException, SAXException, IOException {
        DocumentBuilder builder = newSecureDocumentBuilderFactory().newDocumentBuilder();
        Document document = builder.parse(uri);
        document.getDocumentElement().normalize();
        return document.getDocumentElement();
    }

    /**
     * Parses a project XML document that is already in memory.
     *
     * @param xml the document
     * @return the document element
     * @throws ParserConfigurationException if the parser cannot be configured
     * @throws SAXException                 if the document is not well formed
     * @throws IOException                  if the document cannot be read
     */
    public static Element parseString(String xml) throws ParserConfigurationException, SAXException, IOException {
        DocumentBuilder builder = newSecureDocumentBuilderFactory().newDocumentBuilder();
        Document document = builder.parse(new InputSource(new StringReader(xml)));
        document.getDocumentElement().normalize();
        return document.getDocumentElement();
    }
}
