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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.agentscope.core.event.AgentResultEvent;
import io.agentscope.core.event.ThinkingBlockDeltaEvent;
import io.agentscope.core.event.ToolCallStartEvent;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.MsgRole;
import io.agentscope.core.message.TextBlock;
import io.agentscope.core.model.ChatResponse;
import io.agentscope.core.model.Model;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

class CodingChatCliTest {
    @Test
    void firstDeltaIsFlushedBeforeCompletionAndResultIsPrintedOnce(@TempDir Path cwd)
            throws Exception {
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
        Sinks.Many<ChatResponse> chunks = Sinks.many().unicast().onBackpressureBuffer();
        Model model = mock(Model.class);
        when(model.getModelName()).thenReturn("mock");
        when(model.stream(anyList(), any(), any())).thenReturn(chunks.asFlux());
        Path config =
                Files.writeString(
                        cwd.resolve("agentscope.json"),
                        """
                        {"main":"main","agents":{"main":{"workspace":"workspace"}}}
                        """);
        CodingBootstrap bootstrap =
                CodingBootstrap.builder().configPath(config).cwd(cwd).model(model).build();
        var rendering =
                CompletableFuture.runAsync(
                        () ->
                                CodingChatCli.printReply(
                                        bootstrap.chatUiChannel().sendStream("hello"),
                                        new TerminalAnimation(out, false),
                                        out,
                                        "> ",
                                        "empty"));
        try {
            chunks.tryEmitNext(chunk("苍")).orThrow();
            org.junit.jupiter.api.Assertions.assertTrue(firstFlush.await(30, TimeUnit.SECONDS));
            assertEquals("> 苍", bytes.toString(StandardCharsets.UTF_8));
            chunks.tryEmitNext(chunk("雪")).orThrow();
        } finally {
            chunks.tryEmitComplete().orThrow();
        }
        rendering.get(5, TimeUnit.SECONDS);
        assertEquals("> 苍雪" + System.lineSeparator(), bytes.toString(StandardCharsets.UTF_8));
    }

    @Test
    void reportsRealStepsBeforeText() {
        var bytes = new ByteArrayOutputStream();
        var out = new PrintStream(bytes, true, StandardCharsets.UTF_8);
        CodingChatCli.printReply(
                Flux.just(
                        new io.agentscope.core.event.TextBlockDeltaEvent("r", "b", ""),
                        new ThinkingBlockDeltaEvent("r", "b", "private reasoning"),
                        new ToolCallStartEvent("r", "c", "current_time"),
                        result("完成")),
                new TerminalAnimation(out, true),
                out,
                "> ",
                "empty");
        String output = bytes.toString(StandardCharsets.UTF_8);
        org.junit.jupiter.api.Assertions.assertTrue(output.indexOf("等待模型响应") >= 0);
        org.junit.jupiter.api.Assertions.assertTrue(
                output.indexOf("模型思考中") > output.indexOf("等待模型响应"));
        org.junit.jupiter.api.Assertions.assertTrue(
                output.indexOf("正在调用工具 current_time") > output.indexOf("模型思考中"));
        org.junit.jupiter.api.Assertions.assertFalse(output.contains("private reasoning"));
        org.junit.jupiter.api.Assertions.assertTrue(
                output.endsWith(TerminalAnimation.CLEAR + "> 完成" + System.lineSeparator()));
    }

    @Test
    void resultWithoutDeltasStillPrints() {
        var bytes = new ByteArrayOutputStream();
        var out = new PrintStream(bytes, true, StandardCharsets.UTF_8);
        CodingChatCli.printReply(
                Flux.just(result("完成")), new TerminalAnimation(out, false), out, "> ", "empty");
        assertEquals("> 完成" + System.lineSeparator(), bytes.toString(StandardCharsets.UTF_8));
    }

    private static ChatResponse chunk(String text) {
        return new ChatResponse(
                "reply", List.of(TextBlock.builder().text(text).build()), null, Map.of(), null);
    }

    private static AgentResultEvent result(String text) {
        return new AgentResultEvent(
                Msg.builder().role(MsgRole.ASSISTANT).textContent(text).build());
    }
}
