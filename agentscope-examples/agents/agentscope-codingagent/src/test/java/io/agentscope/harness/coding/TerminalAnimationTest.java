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
package io.agentscope.harness.coding;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class TerminalAnimationTest {
    @Test
    void framesRotateAndShowElapsedTenths() {
        assertTrue(TerminalAnimation.frame(0).contains("✶ 思考中"));
        assertTrue(TerminalAnimation.frame(1499).endsWith("(1.4s)"));
        assertTrue(TerminalAnimation.frame(1500).contains("✻ 梳理思路中"));
    }

    @Test
    void redirectedOutputIsPlain() throws Exception {
        var bytes = new ByteArrayOutputStream();
        var terminal =
                new TerminalAnimation(new PrintStream(bytes, true, StandardCharsets.UTF_8), false);
        terminal.banner();
        terminal.startThinking().run();
        assertEquals(
                "AgentScope Coding Agent CLI" + System.lineSeparator(),
                bytes.toString(StandardCharsets.UTF_8));
    }

    @Test
    void stoppingClearsLineAndPreservesInterrupt() {
        var bytes = new ByteArrayOutputStream();
        var terminal =
                new TerminalAnimation(new PrintStream(bytes, true, StandardCharsets.UTF_8), true);
        Runnable stop = terminal.startThinking();
        Thread.currentThread().interrupt();
        try {
            stop.run();
            assertTrue(Thread.currentThread().isInterrupted());
            assertTrue(bytes.toString(StandardCharsets.UTF_8).endsWith(TerminalAnimation.CLEAR));
        } finally {
            Thread.interrupted();
        }
    }
}
