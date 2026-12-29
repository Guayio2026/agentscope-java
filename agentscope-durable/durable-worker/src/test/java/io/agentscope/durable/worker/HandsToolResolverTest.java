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

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

import io.agentscope.durable.DurableException;
import io.agentscope.durable.DurableJson;
import io.agentscope.durable.DurableTypes.ExecutionRequest;
import io.agentscope.durable.DurableTypes.SessionKey;
import io.agentscope.durable.DurableTypes.ThreadKey;
import io.agentscope.durable.Executor;
import io.agentscope.durable.ToolBinding;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class HandsToolResolverTest {
    private static ToolBinding tool(String name) {
        return new ToolBinding(
                name,
                "v1",
                "local",
                DurableJson.value(Map.of("name", name, "parameters", Map.of())),
                DurableJson.value(Map.of()));
    }

    private static ExecutionRequest request(ToolBinding binding) {
        return new ExecutionRequest(
                "execution",
                new ThreadKey(new SessionKey("tenant", "session"), "main"),
                "turn",
                binding.call("call", DurableJson.value(Map.of())));
    }

    @Test
    void restrictedCatalogKeepsFrozenChecksAndCannotBeWidened() {
        var read = tool("read");
        var shell = tool("shell");
        var executor = mock(Executor.class);
        var installed =
                new HandsToolResolver(
                        Map.of(
                                read,
                                req -> executor,
                                shell,
                                req -> {
                                    throw new AssertionError("disabled factory invoked");
                                }));
        var names = new HashSet<>(Set.of("read"));
        var restricted = installed.only(names);
        names.add("shell");
        assertSame(executor, restricted.apply(request(read)));
        assertThrows(DurableException.class, () -> restricted.apply(request(read.route("other"))));
        assertThrows(DurableException.class, () -> restricted.apply(request(shell)));
        assertThrows(IllegalArgumentException.class, () -> restricted.only(names));
        assertThrows(IllegalArgumentException.class, () -> installed.only(Set.of("typo")));
    }

    @Test
    void emptySelectionExposesNothingAndLeavesParentIntact() {
        var read = tool("read");
        var executor = mock(Executor.class);
        var installed = new HandsToolResolver(Map.of(read, req -> executor));
        var empty = installed.only(Set.of());
        assertThrows(DurableException.class, () -> empty.apply(request(read)));
        assertSame(executor, installed.apply(request(read)));
    }
}
