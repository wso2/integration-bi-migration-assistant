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
package synapse.converter.bir.mediators;

import common.BallerinaModel.Function;
import common.BallerinaModel.Parameter;
import common.BallerinaModel.Statement;
import common.BallerinaModel.TypeDesc.BallerinaType;
import common.BallerinaModel.TypeDesc.BuiltinType;
import synapse.converter.ConversionContext.UnsupportedEntry;
import synapse.converter.ScopeContext;
import synapse.converter.bir.BIRConverter;
import synapse.model.Synapse.Header;
import synapse.model.Synapse.SynapseNode;
import synapse.model.SynapseType;

import java.util.List;

public class HeaderConverter implements BIRConverter<ScopeContext> {

    private static final String TRANSPORT_SCOPE = "transport";
    private static final String CATEGORY = "Unsupported header";
    public static final String REMOVE_HEADER_FUNCTION = "removeHeader";
    public static final String GET_HEADER_FUNCTION = "getHeader";
    public static final String SET_HEADER_FUNCTION = "setHeader";
    public static final String COPY_REQUEST_HEADERS_FUNCTION = "copyRequestHeaders";

    @Override
    public void convert(SynapseNode node, ScopeContext context) {
        Header header = (Header) node;
        if (!TRANSPORT_SCOPE.equals(header.scope())) {
            reportUnsupported(header, context,
                    "SOAP headers (the default scope) are not supported; manual conversion required.");
            return;
        }
        if (header.name().isEmpty()) {
            // MI fails on a nameless transport header at runtime, so there is no behaviour to carry over.
            reportUnsupported(header, context,
                    "A transport header without a name is not supported; manual conversion required.");
            return;
        }
        context.ensureContextAvailable();
        if (header.remove()) {
            addRemoveHeaderFunction(context);
            context.statements().add(new Statement.BallerinaStatement(
                    REMOVE_HEADER_FUNCTION + "(ctx, " + toStringLiteral(header.name()) + ");"));
            return;
        }
        if (header.value().isPresent()) {
            addSetHeader(header, toStringLiteral(header.value().get()), context);
            return;
        }
        // MI sets a header whose expression evaluates to null to "", which is what convertToString(()) gives.
        PropertyConverter.resolveExpression(header.expression().orElseThrow(), false, SynapseType.STRING,
                        new PropertyConverter.ExpressionOrigin("header", header.rawXml()), context)
                .ifPresent(value -> addSetHeader(header, value, context));
    }

    private static void addSetHeader(Header header, String value, ScopeContext context) {
        context.statements().add(new Statement.BallerinaStatement(
                SET_HEADER_FUNCTION + "(ctx, " + toStringLiteral(header.name()) + ", " + value + ");"));
    }

    // MI uses a name or value attribute as the raw string, so it bypasses literal parsing (which reads 42 as an int).
    public static String toStringLiteral(String value) {
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
                .replace("\r", "\\r").replace("\t", "\\t") + "\"";
    }

    // MI's transport header map ignores case, so a header set as X-A is removed by name x-a.
    private static void addRemoveHeaderFunction(ScopeContext context) {
        context.shared().addConverterFunction(new Function(REMOVE_HEADER_FUNCTION,
                List.of(new Parameter("ctx", new BallerinaType("Context")),
                        new Parameter("name", BuiltinType.STRING)),
                List.of(new Statement.BallerinaStatement(
                        "foreach string key in ctx.headers.keys() {"
                                + " if key.equalsIgnoreCaseAscii(name) { _ = ctx.headers.remove(key); } }"))));
    }

    private static void reportUnsupported(Header header, ScopeContext context, String detail) {
        String file = context.shared().currentFile();
        String origin = file.isEmpty() ? "" : " (from " + file + ")";
        String label = header.name().isEmpty() ? "header without a name" : "header '" + header.name() + "'";
        context.statements().add(new Statement.Comment("TODO: Unsupported Synapse " + label + origin + ". " + detail
                + "\nOriginal Synapse:\n" + header.rawXml()));
        context.shared().reportUnsupported(new UnsupportedEntry(CATEGORY, "header", file, detail, header.rawXml()));
    }
}
