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

import io.agentscope.core.event.AgentEvent;
import io.agentscope.core.event.AgentResultEvent;
import io.agentscope.core.event.TextBlockDeltaEvent;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.MsgRole;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

class CodingChatCliTest {
    @Test
    void firstDeltaIsFlushedBeforeCompletionAndResultIsPrintedOnce() throws Exception {
        var bytes = new ByteArrayOutputStream();
        var firstFlush = new CountDownLatch(1);
        var out =
                new PrintStream(bytes, false, StandardCharsets.UTF_8) {
                    @Override
                    public void flush() {
                        super.flush();
                        firstFlush.countDown();
                    }
                };
        Sinks.Many<AgentEvent> events = Sinks.many().unicast().onBackpressureBuffer();
        var rendering =
                CompletableFuture.runAsync(
                        () ->
                                CodingChatCli.printReply(
                                        events.asFlux(),
                                        new TerminalAnimation(out, false),
                                        out,
                                        "> ",
                                        "empty"));
        try {
            events.tryEmitNext(new TextBlockDeltaEvent("r", "b", "苍")).orThrow();
            org.junit.jupiter.api.Assertions.assertTrue(firstFlush.await(5, TimeUnit.SECONDS));
            assertEquals("> 苍", bytes.toString(StandardCharsets.UTF_8));
            events.tryEmitNext(new TextBlockDeltaEvent("r", "b", "雪")).orThrow();
            events.tryEmitNext(result("苍雪")).orThrow();
        } finally {
            events.tryEmitComplete().orThrow();
        }
        rendering.get(5, TimeUnit.SECONDS);
        assertEquals("> 苍雪" + System.lineSeparator(), bytes.toString(StandardCharsets.UTF_8));
    }

    @Test
    void resultWithoutDeltasStillPrints() {
        var bytes = new ByteArrayOutputStream();
        var out = new PrintStream(bytes, true, StandardCharsets.UTF_8);
        CodingChatCli.printReply(
                Flux.just(result("完成")), new TerminalAnimation(out, false), out, "> ", "empty");
        assertEquals("> 完成" + System.lineSeparator(), bytes.toString(StandardCharsets.UTF_8));
    }

    private static AgentResultEvent result(String text) {
        return new AgentResultEvent(
                Msg.builder().role(MsgRole.ASSISTANT).textContent(text).build());
    }
}
