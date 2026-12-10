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
package synapse.converter.bir;

import common.BallerinaModel.Parameter;
import common.BallerinaModel.Resource;
import common.BallerinaModel.Service;
import common.BallerinaModel.Statement;
import common.BallerinaModel.TypeDesc;
import common.BallerinaModel.TypeDesc.BuiltinType;
import synapse.converter.ConversionContext;
import synapse.converter.ResourceContext;
import synapse.model.Synapse.Api;
import synapse.model.Synapse.SynapseNode;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Converts a Synapse {@code <api>} element into a Ballerina HTTP service.
 */
public class APIConverter implements BIRConverter<ConversionContext> {

    public static final String DEFAULT_LISTENER_REF = "httpListener";
    private static final String ROOT_RESOURCE_PATH = ".";
    // Ballerina rest path parameter for a resource that matches any path, and the "any HTTP method"
    // accessor used when the Synapse resource does not restrict its methods.
    private static final String ANY_PATH = "[string... path]";
    private static final String ANY_METHOD = "'default";
    private static final String CALLER_PARAM = "caller";
    private static final String REQUEST_PARAM = "request";
    private static final String FALLBACK_REQUEST_PARAM = "httpRequest";

    // Accessors whose HTTP method may carry a request body, so the generated resource takes an
    // http:Request parameter. GET, HEAD and OPTIONS are excluded. default (any method) is included and
    // matches the escaped keyword form emitted by ANY_METHOD.
    private static final Set<String> REQUEST_BODY_METHODS = Set.of("post", "put", "patch", "delete", "'default");

    @Override
    public void convert(SynapseNode node, ConversionContext context) {
        Api api = (Api) node;
        List<Resource> resources = new ArrayList<>();
        for (SynapseNode child : api.resources()) {
            if (child instanceof synapse.model.Synapse.Resource resource) {
                resources.add(convertResource(resource, context));
            }
        }
        Service service = new Service(api.context(), DEFAULT_LISTENER_REF, resources);
        context.addService(service);
    }

    private static Resource convertResource(synapse.model.Synapse.Resource resource, ConversionContext context) {
        // A resource with no 'methods' matches any HTTP method, mapped to the Ballerina 'default' accessor.
        String method = resource.methods().isBlank() ? ANY_METHOD : resource.methods().toLowerCase(Locale.ROOT);

        List<Parameter> parameters = new ArrayList<>();
        for (String queryParam : resource.queryParams()) {
            parameters.add(new Parameter(queryParam, BuiltinType.STRING));
        }
        parameters.add(new Parameter(CALLER_PARAM, new TypeDesc.BallerinaType("http:Caller")));

        ResourceContext resourceContext = new ResourceContext(context);
        resourceContext.initContext();
        String requestParam = requestParamName(resource);
        boolean readsBody = REQUEST_BODY_METHODS.contains(method);
        if (readsBody) {
            resourceContext.statements().add(
                    new Statement.BallerinaStatement("check emitPayload(ctx, " + requestParam + ");"));
        }

        if (resource.inSequence() != null) {
            MediatorConverters.convertMediators(resource.inSequence().mediators(), resourceContext);
        }

        FaultSequenceConverter.wrap(resourceContext, context, resource.faultSequenceRef(), "faultSequence",
                "resource", true);
        resourceContext.seedMessageInfoFromRequest(requestParam);
        if (readsBody || resourceContext.usesMessageInfo()) {
            parameters.add(new Parameter(requestParam, new TypeDesc.BallerinaType("http:Request")));
        }

        context.addImports(ConversionContext.MAIN_BAL_FILE, resourceContext.importStatements());
        String path = resource.matchAnyPath() ? ANY_PATH : buildResourcePath(resource.path());
        return new Resource(method, path, parameters,
                Optional.of(new TypeDesc.BallerinaType("error?")), resourceContext.statements());
    }

    // Query and path parameters are named after their keys, so the request parameter gives way to both.
    private static String requestParamName(synapse.model.Synapse.Resource resource) {
        Set<String> takenNames = new HashSet<>(resource.queryParams());
        for (String segment : resource.path().split("/")) {
            pathParamName(segment).ifPresent(takenNames::add);
        }
        if (!takenNames.contains(REQUEST_PARAM)) {
            return REQUEST_PARAM;
        }
        String name = FALLBACK_REQUEST_PARAM;
        for (int suffix = 2; takenNames.contains(name); suffix++) {
            name = FALLBACK_REQUEST_PARAM + suffix;
        }
        return name;
    }

    private static String buildResourcePath(String synapsePath) {
        List<String> segments = new ArrayList<>();
        for (String segment : synapsePath.split("/")) {
            if (segment.isEmpty()) {
                continue;
            }
            segments.add(pathParamName(segment).map(name -> "[string " + name + "]").orElse(segment));
        }
        return segments.isEmpty() ? ROOT_RESOURCE_PATH : String.join("/", segments);
    }

    private static Optional<String> pathParamName(String segment) {
        if (segment.startsWith("{") && segment.endsWith("}")) {
            return Optional.of(segment.substring(1, segment.length() - 1));
        }
        return Optional.empty();
    }
}
