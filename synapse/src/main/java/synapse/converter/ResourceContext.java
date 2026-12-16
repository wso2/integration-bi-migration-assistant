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

import common.BallerinaModel.Statement;

/**
 * Scope context for a resource body within a Synapse {@code <api>}. A resource declares its
 * {@code Context ctx} as a local, seeded upfront via {@link #initContext()}.
 */
public final class ResourceContext extends ScopeContext {

    public ResourceContext(ConversionContext shared) {
        this(shared, true);
    }

    public ResourceContext(ConversionContext shared, boolean supportsReply) {
        super(shared);
        setSupportsReply(supportsReply);
    }

    /**
     * Seeds {@code ctx.message} from the {@code http:Request} parameter {@code requestParam} when this resource's
     * mediation reads the message's built-in fields. Replaces the {@code ctx} declaration at index 0, so
     * it runs after any fault-handler wrapping.
     */
    public void seedMessageInfoFromRequest(String requestParam) {
        if (!usesMessageInfo()) {
            return;
        }
        assert contextAvailable() && !statements().isEmpty() : "ctx must be declared at statement index 0";
        statements().set(0, new Statement.BallerinaStatement(
                "Context ctx = {variables: {}, caller: caller, message: newMessageInfo(" + requestParam + ")};"));
    }
}
