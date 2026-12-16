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
package synapse.model;

import synapse.model.DependencyGraph.ArtifactNode;
import synapse.model.Synapse.Api;
import synapse.model.Synapse.Call;
import synapse.model.Synapse.CallEndpoint;
import synapse.model.Synapse.Endpoint;
import synapse.model.Synapse.FaultSequence;
import synapse.model.Synapse.FaultSequenceRef;
import synapse.model.Synapse.InSequence;
import synapse.model.Synapse.InboundEndpoint;
import synapse.model.Synapse.Kind;
import synapse.model.Synapse.Resource;
import synapse.model.Synapse.Sequence;
import synapse.model.Synapse.SequenceMediator;
import synapse.model.Synapse.SynapseNode;
import synapse.model.Synapse.Unsupported;
import synapse.reader.SynapseConfigReader;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Resolves the artifacts that a given {@link ArtifactNode} depends on.
 *
 * <p>Collects {@code <sequence key>} and {@code <call>} endpoint-key references. An unknown sequence key is
 * reported as unresolved; an unknown endpoint key is left to the call converter.
 */
public class DependencyResolver {

    private final Map<String, ArtifactNode> sequencesByName;
    private final Map<String, ArtifactNode> endpointsByName;
    private final Set<ArtifactNode> unresolvedNodes = new LinkedHashSet<>();

    public DependencyResolver(List<ArtifactNode> nodes) {
        this.sequencesByName = new HashMap<>();
        this.endpointsByName = new HashMap<>();
        for (ArtifactNode node : nodes) {
            if (node.kind() == Kind.SEQUENCE) {
                sequencesByName.put(node.name(), node);
            } else if (node.kind() == Kind.ENDPOINT) {
                endpointsByName.put(node.name(), node);
            }
        }
    }

    public List<ArtifactNode> resolve(ArtifactNode artifact) {
        Set<String> sequenceKeys = new LinkedHashSet<>();
        Set<String> endpointKeys = new LinkedHashSet<>();
        collectKeys(findArtifact(artifact), sequenceKeys, endpointKeys);

        List<ArtifactNode> resolved = new ArrayList<>();
        for (String key : sequenceKeys) {
            ArtifactNode dependency = sequencesByName.get(key);
            if (dependency != null) {
                resolved.add(dependency);
            } else {
                unresolvedNodes.add(new ArtifactNode(Kind.SEQUENCE + ":" + key, key, Kind.SEQUENCE, null));
            }
        }
        endpointKeys.stream().map(endpointsByName::get).filter(Objects::nonNull).forEach(resolved::add);
        return resolved;
    }

    public Set<ArtifactNode> unresolvedNodes() {
        return unresolvedNodes;
    }

    public static SynapseNode findArtifact(ArtifactNode artifact) {
        for (SynapseNode node : SynapseConfigReader.parse(artifact.file().toFile())) {
            if (matches(node, artifact)) {
                return node;
            }
        }
        throw new IllegalStateException("Artifact '" + artifact.id() + "' not found in " + artifact.file());
    }

    private static boolean matches(SynapseNode node, ArtifactNode artifact) {
        return switch (node) {
            case Api api -> artifact.kind() == Kind.API && api.name().equals(artifact.name());
            case Sequence sequence -> artifact.kind() == Kind.SEQUENCE
                    && sequence.name().equals(artifact.name());
            case InboundEndpoint inboundEndpoint -> artifact.kind() == Kind.INBOUND_ENDPOINT
                    && inboundEndpoint.name().equals(artifact.name());
            case Endpoint endpoint -> artifact.kind() == Kind.ENDPOINT
                    && endpoint.name().equals(artifact.name());
            default -> false;
        };
    }

    private void collectKeys(SynapseNode node, Set<String> sequenceKeys, Set<String> endpointKeys) {
        switch (node) {
            case Api api -> api.resources().forEach(resource -> collectKeys(resource, sequenceKeys, endpointKeys));
            case Resource resource -> {
                if (resource.inSequence() != null) {
                    collectKeys(resource.inSequence(), sequenceKeys, endpointKeys);
                }
                switch (resource.faultSequenceRef()) {
                    case FaultSequenceRef.KeyRef(String key) -> sequenceKeys.add(key);
                    case FaultSequenceRef.Inline(FaultSequence faultSequence) ->
                            collectKeys(faultSequence, sequenceKeys, endpointKeys);
                    case FaultSequenceRef.None ignored -> { }
                }
                addImplicitDefaultFaultSequenceKey(resource, sequenceKeys);
            }
            case InSequence inSequence ->
                    inSequence.mediators().forEach(mediator -> collectKeys(mediator, sequenceKeys, endpointKeys));
            case FaultSequence faultSequence ->
                    faultSequence.mediators().forEach(mediator -> collectKeys(mediator, sequenceKeys, endpointKeys));
            case Sequence sequence ->
                    sequence.mediators().forEach(mediator -> collectKeys(mediator, sequenceKeys, endpointKeys));
            case SequenceMediator sequenceMediator -> sequenceKeys.add(sequenceMediator.key());
            case Call call -> {
                if (call.endpoint() instanceof CallEndpoint.KeyRef(String key)) {
                    endpointKeys.add(key);
                }
            }
            case InboundEndpoint inboundEndpoint -> {
                sequenceKeys.add(inboundEndpoint.sequenceKey());
                if (inboundEndpoint.onErrorRef() instanceof FaultSequenceRef.KeyRef(String key)) {
                    sequenceKeys.add(key);
                } else if (inboundEndpoint.onErrorRef() instanceof FaultSequenceRef.None
                        && sequencesByName.containsKey(Synapse.DEFAULT_FAULT_SEQUENCE_KEY)) {
                    // Unlike Resource, an unresolved onError="X" does NOT fall back to the default fault
                    // sequence in real Synapse - it throws (ContinuationStackManager#pushRootFaultHandler
                    // ForSequence calls handleException instead of falling through). Only "no onError at
                    // all" gets the implicit dependency here.
                    sequenceKeys.add(Synapse.DEFAULT_FAULT_SEQUENCE_KEY);
                }
            }
            case Unsupported unsupported ->
                    unsupported.children().forEach(child -> collectKeys(child, sequenceKeys, endpointKeys));
            default -> { }
        }
    }

    // A resource with no faultSequence at all, or a faultSequence key that names no known sequence,
    // implicitly depends on the project's "fault" sequence when one exists.
    private void addImplicitDefaultFaultSequenceKey(Resource resource, Set<String> sequenceKeys) {
        Predicate<String> sequenceExists = sequencesByName::containsKey;
        if (resource.fallsBackToDefaultFaultSequence(sequenceExists)
                && sequencesByName.containsKey(Synapse.DEFAULT_FAULT_SEQUENCE_KEY)) {
            sequenceKeys.add(Synapse.DEFAULT_FAULT_SEQUENCE_KEY);
        }
    }
}
