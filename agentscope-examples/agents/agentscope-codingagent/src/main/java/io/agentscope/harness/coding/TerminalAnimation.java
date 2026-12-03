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

import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.PrintStream;
import java.util.Locale;
import java.util.Map;
import javax.imageio.ImageIO;

final class TerminalAnimation {
    static final String CLEAR = "\r\u001B[2K";
    private static final String RESET = "\u001B[0m";
    private static final String STARS = "✶✳✢✻✽✦";
    private static final int[] COLORS = {51, 81, 111, 141, 177, 135};
    private static final String[] STATES = {"思考中", "梳理思路中", "检索工具中", "组织回答中"};
    private final PrintStream out;
    private final boolean interactive;

    private final boolean sixel;
    private final String[] idleFrames = new String[6];
    static final java.util.List<Integer> IDLE_SEQUENCE = java.util.List.of(0, 1, 0, 1, 2, 3, 4, 5);
    static final java.util.List<Integer> IDLE_DELAYS =
            java.util.List.of(700, 700, 700, 700, 180, 420, 180, 900);

    TerminalAnimation(PrintStream out, boolean interactive) {
        this(out, interactive, supportsSixel(System.getenv()));
    }

    static boolean supportsSixel(Map<String, String> env) {
        String term = env.getOrDefault("TERM", "");
        if ("true".equalsIgnoreCase(env.get("AGENTSCOPE_CLI_SIXEL"))) return true;
        if (term.equals("dumb") || env.containsKey("TMUX") || term.startsWith("screen"))
            return false;
        return !env.getOrDefault("WT_SESSION", "").isBlank()
                || term.contains("sixel")
                || term.equals("mlterm")
                || term.equals("yaft-256color");
    }

    TerminalAnimation(PrintStream out, boolean interactive, boolean sixel) {
        this.sixel = sixel;
        this.out = out;
        this.interactive = interactive;
    }

    String style(String codes, String text) {
        return interactive ? "\u001B[" + codes + "m" + text + RESET : text;
    }

    void banner(String workspace, String model) throws InterruptedException, IOException {
        String title = "Aoyuki · AgentScope Coding Agent";
        if (!interactive) {
            out.println(title);
            return;
        }
        String[] info = {
            style("1;96", title),
            style("32", "✓ 已就绪"),
            "",
            "工作区  " + workspace,
            "模型    " + model,
            "",
            style("36", "review <pr_url>") + "  审 PR",
            style("36", "/exit") + "  退出"
        };
        if (sixel) {
            for (int i = 0; i < idleFrames.length; i++) {
                BufferedImage frame =
                        ImageIO.read(TerminalAnimation.class.getResource("logo-" + i + ".png"));
                idleFrames[i] = SixelEncoder.encode(frame);
            }
            // Fixed origin for redraws, including when the input wraps onto another line.
            int rows = 15;
            int column = 34;
            out.print("\033[2J\033[H\0337");
            out.print(idleFrames[0]);
            out.print("\0338\033[" + ((rows - info.length) / 2) + "B");
            for (String line : info) {
                out.print("\033[" + column + "G" + line + "\r\n");
            }
            out.print("\r\n".repeat(rows - (rows - info.length) / 2 - info.length));
            out.flush();
            return;
        }
        BufferedImage logo = ImageIO.read(TerminalAnimation.class.getResource("logo.png"));
        BufferedImage thumbnail = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = thumbnail.createGraphics();
        graphics.drawImage(logo.getScaledInstance(32, 32, Image.SCALE_AREA_AVERAGING), 0, 0, null);
        graphics.dispose();
        logo = thumbnail;
        int rows = logo.getHeight() / 2;
        int top = (rows - info.length) / 2;
        for (int row = 0; row < rows; row++) {
            StringBuilder line = new StringBuilder();
            for (int x = 0; x < logo.getWidth(); x++) {
                int upper = logo.getRGB(x, row * 2);
                int lower = logo.getRGB(x, row * 2 + 1);
                boolean hasUpper = (upper >>> 24) != 0;
                boolean hasLower = (lower >>> 24) != 0;
                if (!hasUpper || !hasLower) {
                    line.append(RESET);
                }
                if (hasUpper) {
                    color(line, 38, upper);
                    if (hasLower) {
                        color(line, 48, lower);
                    }
                    line.append('▀');
                } else if (hasLower) {
                    color(line, 38, lower);
                    line.append('▄');
                } else {
                    line.append(' ');
                }
            }
            line.append(RESET);
            if (row >= top && row < top + info.length) {
                line.append("   ").append(info[row - top]);
            }
            out.println(line);
            out.flush();
            if (row + 1 < rows) {
                Thread.sleep(22);
            }
        }
    }

    private static void color(StringBuilder line, int channel, int rgb) {
        line.append("\u001B[")
                .append(channel)
                .append(";2;")
                .append((rgb >> 16) & 255)
                .append(';')
                .append((rgb >> 8) & 255)
                .append(';')
                .append(rgb & 255)
                .append('m');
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

    Runnable startIdle() {
        if (!interactive || !sixel) return () -> {};
        Thread thread =
                new Thread(
                        () -> {
                            int step = 0;
                            try {
                                while (!Thread.currentThread().isInterrupted()) {
                                    Thread.sleep(IDLE_DELAYS.get(step));
                                    step = (step + 1) % IDLE_SEQUENCE.size();
                                    synchronized (out) {
                                        out.print(
                                                "\0337\033[H"
                                                        + idleFrames[IDLE_SEQUENCE.get(step)]
                                                        + "\0338");
                                        out.flush();
                                    }
                                }
                            } catch (InterruptedException done) {
                                // First input completed.
                            }
                        },
                        "coding-cli-idle");
        thread.setDaemon(true);
        thread.start();
        return () -> stop(thread);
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
            stop(thread);
            out.print(CLEAR);
            out.flush();
        };
    }

    private static void stop(Thread thread) {
        thread.interrupt();
        boolean interrupted = false;
        while (thread.isAlive()) {
            try {
                thread.join();
            } catch (InterruptedException e) {
                interrupted = true;
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
