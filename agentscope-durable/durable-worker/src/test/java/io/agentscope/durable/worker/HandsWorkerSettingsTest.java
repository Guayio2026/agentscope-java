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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

import io.agentscope.durable.store.RecordStore;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class HandsWorkerSettingsTest {
    private final Map<String, String> env =
            new HashMap<>(
                    Map.of(
                            "HANDS_ENDPOINT",
                            "https://brain.example.invalid/local/",
                            "HANDS_ROUTE",
                            "local"));

    private SseHandsWorker.Builder configured() {
        return SseHandsWorker.builderFromEnvironment(
                env,
                mock(RecordStore.class),
                request -> {
                    throw new AssertionError();
                });
    }

    @Test
    void loadsSeparateLimitsWithoutStartingTheWorker() {
        env.put("HANDS_PARALLELISM", "3");
        env.put("HANDS_RECOVERY_PARALLELISM", "2");
        env.put("HANDS_POLL_MILLIS", "1000");
        try (var worker = configured().build()) {
            assertFalse(worker.status().started());
            assertEquals(3, worker.status().startCapacity());
            assertEquals(2, worker.status().recoveryCapacity());
        }
    }

    @Test
    void retainsDefaultsAndAllowsBuilderOverrides() {
        try (var worker = configured().build()) {
            assertEquals(16, worker.status().startCapacity());
            assertEquals(8, worker.status().recoveryCapacity());
        }
        env.put("HANDS_PARALLELISM", "4");
        try (var worker = configured().parallelism(2, 1).build()) {
            assertEquals(2, worker.status().startCapacity());
        }
    }

    @Test
    void rejectsMissingIdentityAndInvalidLimitsBeforeStart() {
        for (String key :
                List.of("HANDS_PARALLELISM", "HANDS_RECOVERY_PARALLELISM", "HANDS_POLL_MILLIS")) {
            for (String value : List.of("0", "-1", "invalid", "2147483648")) {
                env.put(key, value);
                assertThrows(IllegalArgumentException.class, this::configured);
            }
            env.remove(key);
        }
        env.put("HANDS_ENDPOINT", "https://brain.example.invalid/missing-slash");
        assertThrows(IllegalArgumentException.class, this::configured);
        env.put("HANDS_ENDPOINT", "https://brain.example.invalid/");
        env.remove("HANDS_ROUTE");
        assertThrows(IllegalArgumentException.class, this::configured);
    }
}
