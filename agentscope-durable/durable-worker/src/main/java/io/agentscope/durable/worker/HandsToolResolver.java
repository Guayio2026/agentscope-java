/*
 * Copyright 2024-2026 the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package io.agentscope.durable.worker;

import io.agentscope.durable.DurableException;
import io.agentscope.durable.DurableTypes.ExecutionRequest;
import io.agentscope.durable.Executor;
import io.agentscope.durable.ToolBinding;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

/** Resolves only the tool contracts installed on this Hands at startup. */
public final class HandsToolResolver implements Function<ExecutionRequest, Executor> {
    private final Map<String, ToolBinding> catalog;
    private final Map<ToolBinding, Function<ExecutionRequest, Executor>> executors;

    public HandsToolResolver(Map<ToolBinding, Function<ExecutionRequest, Executor>> executors) {
        this.executors = Map.copyOf(executors);
        this.catalog = ToolBinding.catalog(this.executors.keySet());
    }

    /**
     * Restrict a local Worker to explicitly configured tool names. An empty set exposes nothing.
     * Unknown names fail at startup. Contract verification and per-call authorization still apply.
     */
    public HandsToolResolver only(Set<String> names) {
        var allowed = new LinkedHashMap<ToolBinding, Function<ExecutionRequest, Executor>>();
        for (String name : Set.copyOf(names)) {
            var binding = catalog.get(name);
            if (binding == null) throw new IllegalArgumentException("Unknown Hands tool: " + name);
            allowed.put(binding, executors.get(binding));
        }
        return new HandsToolResolver(allowed);
    }

    @Override
    public Executor apply(ExecutionRequest request) {
        var tool = catalog.get(request.call().name());
        if (tool == null)
            throw new DurableException(
                    DurableException.Code.INCOMPATIBLE,
                    "Unknown Hands tool: " + request.call().name());
        tool.verify(request);
        return Objects.requireNonNull(executors.get(tool).apply(request), "Missing tool executor");
    }
}
