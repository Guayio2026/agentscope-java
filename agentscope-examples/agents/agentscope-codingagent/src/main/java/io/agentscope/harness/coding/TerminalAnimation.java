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

import java.io.PrintStream;
import java.util.Locale;

final class TerminalAnimation {
    static final String CLEAR = "\r\u001B[2K";
    private static final String RESET = "\u001B[0m";
    private static final String STARS = "✶✳✢✻✽✦";
    private static final int[] COLORS = {51, 81, 111, 141, 177, 135};
    private static final String[] STATES = {"思考中", "梳理思路中", "检索工具中", "组织回答中"};
    private final PrintStream out;
    private final boolean interactive;

    TerminalAnimation(PrintStream out, boolean interactive) {
        this.out = out;
        this.interactive = interactive;
    }

    String style(String codes, String text) {
        return interactive ? "\u001B[" + codes + "m" + text + RESET : text;
    }

    void banner() throws InterruptedException {
        String[] words = {"AgentScope", " Coding", " Agent", " CLI"};
        StringBuilder line = new StringBuilder();
        for (int i = 0; i < words.length; i++) {
            line.append(style("1;38;5;" + COLORS[i], words[i]));
            if (interactive && i < words.length - 1) {
                out.print(CLEAR + line);
                out.flush();
                Thread.sleep(150);
            }
        }
        out.println((interactive ? CLEAR : "") + line);
    }

    static String frame(long millis) {
        int i = (int) (millis / 100 % STARS.length());
        return CLEAR
                + "\u001B[38;5;"
                + COLORS[i]
                + "m"
                + STARS.charAt(i)
                + " "
                + STATES[(int) (millis / 1500 % STATES.length)]
                + RESET
                + String.format(Locale.ROOT, " (%d.%ds)", millis / 1000, millis / 100 % 10);
    }

    Runnable startThinking() {
        if (!interactive) {
            return () -> {};
        }
        long start = System.nanoTime();
        out.print(frame(0));
        out.flush();
        Thread thread =
                new Thread(
                        () -> {
                            try {
                                while (!Thread.currentThread().isInterrupted()) {
                                    Thread.sleep(100);
                                    out.print(frame((System.nanoTime() - start) / 1_000_000));
                                    out.flush();
                                }
                            } catch (InterruptedException done) {
                                // The caller is ready to print the response.
                            }
                        },
                        "coding-cli-spinner");
        thread.setDaemon(true);
        thread.start();
        return () -> {
            thread.interrupt();
            boolean interrupted = false;
            while (thread.isAlive()) {
                try {
                    thread.join();
                } catch (InterruptedException e) {
                    interrupted = true;
                }
            }
            out.print(CLEAR);
            out.flush();
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        };
    }
}
