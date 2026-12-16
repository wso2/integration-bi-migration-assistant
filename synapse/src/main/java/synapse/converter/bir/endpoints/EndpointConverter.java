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
package synapse.converter.bir.endpoints;

import synapse.converter.ConversionContext;
import synapse.converter.bir.BIRConverter;
import synapse.model.Synapse.Endpoint;
import synapse.model.Synapse.EndpointLeaf.HttpLeaf;
import synapse.model.Synapse.SynapseNode;
import synapse.model.Synapse.UnsupportedPart;

/**
 * Converts a named Synapse {@code <endpoint>}: reports the settings no leaf type can map, then hands the endpoint to
 * the converter for its leaf type.
 */
public class EndpointConverter implements BIRConverter<ConversionContext> {

    @Override
    public void convert(SynapseNode node, ConversionContext context) {
        Endpoint endpoint = (Endpoint) node;
        for (UnsupportedPart part : endpoint.unsupportedParts()) {
            HttpEndpointConverter.report(context, HttpEndpointConverter.UNSUPPORTED_CATEGORY, part.tag(),
                    "Endpoint '" + endpoint.name() + "' " + part.description()
                            + " has no http:Client equivalent; manual conversion required.", part.rawXml());
        }
        switch (endpoint.leaf()) {
            case HttpLeaf http -> HttpEndpointConverter.convert(endpoint, http, context);
        }
    }
}
