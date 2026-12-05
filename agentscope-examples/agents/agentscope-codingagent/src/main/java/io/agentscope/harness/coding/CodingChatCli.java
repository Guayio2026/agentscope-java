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

import io.agentscope.core.event.AgentEvent;
import io.agentscope.core.event.AgentResultEvent;
import io.agentscope.core.event.TextBlockDeltaEvent;
import io.agentscope.core.event.ThinkingBlockDeltaEvent;
import io.agentscope.core.event.ToolCallStartEvent;
import io.agentscope.core.event.ToolResultEndEvent;
import io.agentscope.core.model.Model;
import io.agentscope.core.tool.Toolkit;
import io.agentscope.harness.agent.gateway.channel.chatui.ChatUiChannel;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Objects;
import reactor.core.publisher.Flux;

/**
 * Local CLI entry point for the Coding Agent.
 *
 * <p>Starts the {@link CodingBootstrap}, obtains the {@link ChatUiChannel}, and runs an
 * interactive REPL loop on standard input/output. Does not require a webhook — suitable for local
 * development and smoke-testing.
 *
 * <h2>Run</h2>
 *
 * <pre>
 * export DASHSCOPE_API_KEY=your_key_here
 * mvn -pl agentscope-examples/agents/agentscope-codingagent -am compile \
 *     org.codehaus.mojo:exec-maven-plugin:3.6.3:java \
 *     -Dexec.mainClass=io.agentscope.harness.coding.CodingChatCli
 * </pre>
 *
 * <h2>Subcommands</h2>
 *
 * <ul>
 *   <li>{@code review <pr_url>} — trigger the reviewer agent on the given PR URL
 *   <li>Any other text — send to the coding agent
 * </ul>
 *
 * <p>Type {@code /exit} or {@code /quit} to terminate.
 */
public class CodingChatCli {

    public static void main(String[] args) throws Exception {
        boolean interactive = TerminalAnimation.isInteractive();
        PrintStream out = TerminalAnimation.consoleOutput(interactive);
        TerminalAnimation terminal = new TerminalAnimation(out, interactive);

        Path cwd = Paths.get(System.getProperty("user.dir"));
        Model model = buildModel();

        Toolkit codingToolkit = CodingBootstrap.createCodingToolkit();

        // skipConfigFile: the local CLI configures coding+reviewer entirely in code (the
        // withDualCodingAgents call below), so the bootstrap must NOT also try to load
        // ~/.agentscope/codingagent/agentscope.json — if a user has hand-edited that file, its
        // entries would conflict with (and override) what the CLI wires up here. Reviewer toolkit
        // is null because the CLI does not wire the dispatcher / findings store — `review <pr_url>`
        // degrades to a plain prompt.
        CodingBootstrap bootstrap =
                CodingBootstrap.builder()
                        .cwd(cwd)
                        .model(model)
                        .skipConfigFile(true)
                        .withDualCodingAgents(codingToolkit, null)
                        .build();

        ChatUiChannel chat = bootstrap.chatUiChannel();

        terminal.banner();

        try (BufferedReader reader =
                new BufferedReader(
                        new InputStreamReader(
                                System.in,
                                System.console() == null
                                        ? java.nio.charset.StandardCharsets.UTF_8
                                        : System.console().charset()))) {
            boolean firstPrompt = true;
            String line;
            while (true) {
                out.print(terminal.style("1;96", "You> "));
                out.flush();
                if (firstPrompt) {
                    Runnable stopIdle = terminal.startIdle();
                    try {
                        line = reader.readLine();
                    } finally {
                        stopIdle.run();
                    }
                    firstPrompt = false;
                } else {
                    line = reader.readLine();
                }
                if (line == null
                        || line.equalsIgnoreCase("/exit")
                        || line.equalsIgnoreCase("/quit")) {
                    out.println("Goodbye.");
                    break;
                }
                if (line.isBlank()) {
                    continue;
                }

                if (line.startsWith("review ")) {
                    String prUrl = line.substring("review ".length()).trim();
                    dispatchReviewer(out, chat, prUrl, terminal);
                    continue;
                }

                String input = line;
                try {
                    printReply(
                            Flux.defer(() -> chat.sendStream(input)),
                            terminal,
                            out,
                            terminal.style("33", "Aoyuki> "),
                            "[no text response]");
                } catch (Exception e) {
                    System.err.println("[Error] " + e.getMessage());
                }
                out.println();
            }
        }

        bootstrap.stop();
    }

    private static void dispatchReviewer(
            PrintStream out, ChatUiChannel chat, String prUrl, TerminalAnimation terminal) {
        if (prUrl.isBlank()) {
            System.err.println("[Error] Usage: review <pr_url>");
            return;
        }
        out.println(terminal.style("33", "Reviewer> ") + "Triggering review of: " + prUrl);
        String reviewPrompt =
                "Please review the following pull request and provide detailed feedback: " + prUrl;
        try {
            printReply(
                    Flux.defer(() -> chat.sendStream(reviewPrompt)),
                    terminal,
                    out,
                    "",
                    "[no reviewer response]");
        } catch (Exception e) {
            System.err.println("[Error] Reviewer dispatch failed: " + e.getMessage());
        }
        out.println();
    }

    private static Model buildModel() {
        return io.agentscope.harness.coding.agent.CodingAgentFactory.buildModel();
    }

    static void printReply(
            Flux<AgentEvent> events,
            TerminalAnimation terminal,
            PrintStream out,
            String prefix,
            String emptyReply) {
        Runnable stop = terminal.startThinking();
        boolean printed = false;
        String lastBlock = null;
        String lastReply = null;
        try (var stream = events.toStream(1)) {
            var iterator = stream.iterator();
            while (iterator.hasNext()) {
                AgentEvent event = iterator.next();
                if (event.getSource() != null) continue;
                if (!printed) {
                    if (event instanceof ThinkingBlockDeltaEvent) {
                        terminal.updateStatus("模型思考中");
                    } else if (event instanceof ToolCallStartEvent tool) {
                        String name = tool.getToolCallName();
                        terminal.updateStatus(
                                "正在调用工具 "
                                        + (name == null
                                                ? ""
                                                : name.replaceAll("[^a-zA-Z0-9_.-]", "")));
                    } else if (event instanceof ToolResultEndEvent) {
                        terminal.updateStatus("等待模型回答");
                    }
                }
                String text;
                if (event instanceof TextBlockDeltaEvent delta) {
                    text = delta.getDelta();
                    if (text == null || text.isEmpty()) continue;
                    if (printed
                            && (!Objects.equals(lastBlock, delta.getBlockId())
                                    || !Objects.equals(lastReply, delta.getReplyId()))) {
                        out.println();
                    }
                    lastBlock = delta.getBlockId();
                    lastReply = delta.getReplyId();
                } else if (!printed
                        && event instanceof AgentResultEvent result
                        && result.getResult() != null) {
                    text = result.getResult().getTextContent();
                    if (text.isEmpty()) text = emptyReply;
                } else {
                    continue;
                }
                if (!printed) {
                    stop.run();
                    printed = true;
                    out.print(prefix);
                }
                out.print(text);
                out.flush();
            }
        } finally {
            if (printed) out.println();
            else stop.run();
        }
    }
}
