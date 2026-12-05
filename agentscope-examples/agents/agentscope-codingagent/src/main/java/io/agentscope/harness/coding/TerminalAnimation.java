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
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import javax.imageio.ImageIO;

final class TerminalAnimation {
    private static final String RESET = "\u001B[0m";
    static final String CLEAR = RESET + "\r\u001B[2K";
    private static final String STARS = "✶✢✻✽✦✧";
    private static final int[] COLORS = {51, 81, 111, 141, 177, 135};
    private String status;
    private long started;
    private final PrintStream out;
    private final boolean interactive;

    private final boolean sixel;
    private final String spinner;
    private String[] avatars;
    private int avatarIndex;

    static boolean isInteractive() throws InterruptedException {
        if (System.console() != null) return true;
        if (!System.getProperty("os.name").startsWith("Windows")
                || System.getenv().getOrDefault("WT_SESSION", "").isBlank()) return false;
        // WT_SESSION also survives output redirection. Inspect the inherited stdout handle.
        String root = System.getenv("SystemRoot");
        if (root == null) return false;
        try {
            return new ProcessBuilder(
                                    Path.of(
                                                    root,
                                                    "System32",
                                                    "WindowsPowerShell",
                                                    "v1.0",
                                                    "powershell.exe")
                                            .toString(),
                                    "-NoProfile",
                                    "-NonInteractive",
                                    "-Command",
                                    "if ([Console]::IsOutputRedirected) { exit 1 } else { exit 0 }")
                            .inheritIO()
                            .start()
                            .waitFor()
                    == 0;
        } catch (IOException unavailable) {
            return false;
        }
    }

    // Windows can expose different input and output code pages. The JVM may report
    // GBK for stdout even when the attached console expects UTF-8.
    static PrintStream consoleOutput(boolean interactive) throws InterruptedException {
        if (!interactive || !System.getProperty("os.name").startsWith("Windows")) return System.out;
        String root = System.getenv("SystemRoot");
        if (root == null) return System.out;
        try {
            int codePage =
                    new ProcessBuilder(
                                    Path.of(
                                                    root,
                                                    "System32",
                                                    "WindowsPowerShell",
                                                    "v1.0",
                                                    "powershell.exe")
                                            .toString(),
                                    "-NoProfile",
                                    "-NonInteractive",
                                    "-Command",
                                    "exit ([Console]::OutputEncoding.CodePage)")
                            .inheritIO()
                            .start()
                            .waitFor();
            return consoleOutput(System.out, codePage);
        } catch (IOException unavailable) {
            return System.out;
        }
    }

    static PrintStream consoleOutput(PrintStream out, int codePage) {
        return codePage == 65001 ? new PrintStream(out, true, StandardCharsets.UTF_8) : out;
    }

    static String spinnerFor(Charset charset) {
        return charset.newEncoder().canEncode(STARS) ? STARS : "|/-\\";
    }

    TerminalAnimation(PrintStream out, boolean interactive) {
        this(
                out,
                interactive,
                supportsSixel(
                        System.getenv(), System.getProperty("os.name").startsWith("Windows")));
    }

    static boolean supportsSixel(Map<String, String> env, boolean windows) {
        String term = env.getOrDefault("TERM", "");
        if ("true".equalsIgnoreCase(env.get("AGENTSCOPE_CLI_SIXEL"))) return true;
        if (!env.getOrDefault("WT_SESSION", "").isBlank()) return true;
        if (windows || term.equals("dumb") || env.containsKey("TMUX") || term.startsWith("screen"))
            return false;
        return term.contains("sixel") || term.equals("mlterm") || term.equals("yaft-256color");
    }

    TerminalAnimation(PrintStream out, boolean interactive, boolean sixel) {
        this.sixel = sixel;
        this.out = out;
        this.interactive = interactive;
        this.spinner =
                out == System.out
                        ? spinnerFor(
                                Charset.forName(
                                        System.getProperty(
                                                "stdout.encoding",
                                                System.getProperty(
                                                        "sun.stdout.encoding",
                                                        Charset.defaultCharset().name()))))
                        : STARS;
    }

    String style(String codes, String text) {
        return interactive ? "\u001B[" + codes + "m" + text + RESET : text;
    }

    void banner() throws InterruptedException, IOException {
        String title = "Aoyuki · AgentScope Coding Agent";
        if (!interactive) {
            out.println(title);
            return;
        }
        String[] info = {
            style("38;5;111", "▄████▄  ▄████▄  ██  ██  ██  ██  ██  ▄█  ██████"),
            style("38;5;111", "██  ██  ██  ██  ▀█▄▄█▀  ██  ██  ██▄█▀     ██"),
            style("38;5;111", "██████  ██  ██    ██    ██  ██  ████      ██"),
            style("38;5;111", "██  ██  ██  ██    ██    ██  ██  ██▀█▄     ██"),
            style("38;5;111", "██  ██  ▀████▀    ██    ▀████▀  ██  ▀█  ██████"),
            "",
            style("38;5;111", "✦ 苍雪   ● 在线")
        };
        if (sixel) {
            if (avatars == null) {
                String[] frames = new String[6];
                for (int i = 0; i < frames.length; i++) {
                    frames[i] =
                            SixelEncoder.encode(
                                    ImageIO.read(
                                            TerminalAnimation.class.getResource(
                                                    "logo-" + i + ".png")));
                }
                avatars = frames;
                // Release the scrolling region when the CLI exits.
                Runtime.getRuntime()
                        .addShutdownHook(
                                new Thread(
                                        () -> {
                                            out.print("\0337\033[r\0338");
                                            out.flush();
                                        }));
            }
            avatarIndex = 0;
            out.print("\033[2J\033[H" + avatars[0]);
            out.print("\033[7;34H" + style("38;5;111", "▄▀█ █▀█ █▄█ █ █ █▄▀ █"));
            out.print("\033[8;34H" + style("38;5;111", "█▀█ █▄█  █  █▄█ █ █ █"));
            out.print("\033[16;r\033[16;1H");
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
            StringBuilder line = new StringBuilder(RESET);
            for (int x = 0; x < logo.getWidth(); x++) {
                int upper = logo.getRGB(x, row * 2);
                int lower = logo.getRGB(x, row * 2 + 1);
                boolean hasUpper = (upper >>> 24) >= 128;
                boolean hasLower = (lower >>> 24) >= 128;
                if (hasUpper || hasLower) {
                    color(line, 38, hasUpper ? upper : lower);
                    line.append(hasUpper && hasLower ? '█' : hasUpper ? '▀' : '▄');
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

    static String frame(long millis, String status) {
        return frame(millis, status, STARS);
    }

    private static String frame(long millis, String status, String spinner) {
        int i = (int) (millis / 100 % spinner.length());
        return CLEAR
                + "\u001B[38;5;"
                + COLORS[i % COLORS.length]
                + "m"
                + spinner.charAt(i)
                + " "
                + status
                + RESET
                + String.format(Locale.ROOT, " (%d.%ds)", millis / 1000, millis / 100 % 10);
    }

    Runnable startIdle() {
        return () -> {};
    }

    Runnable startThinking() {
        if (!interactive) {
            return () -> {};
        }
        started = System.nanoTime();
        status = "等待模型响应";
        renderStatus();
        Thread thread =
                new Thread(
                        () -> {
                            try {
                                while (!Thread.currentThread().isInterrupted()) {
                                    Thread.sleep(100);
                                    renderStatus();
                                }
                            } catch (InterruptedException done) {
                                // The caller is ready to print the response.
                            } finally {
                                drawAvatar(0);
                                out.print(CLEAR);
                                out.flush();
                            }
                        },
                        "coding-cli-spinner");
        thread.setDaemon(true);
        thread.start();
        return () -> stop(thread);
    }

    synchronized void updateStatus(String next) {
        if (interactive && !next.equals(status)) {
            status = next;
            renderStatus();
        }
    }

    private synchronized void renderStatus() {
        long millis = (System.nanoTime() - started) / 1_000_000;
        if (avatars != null) drawAvatar((int) (millis / 300 % avatars.length));
        out.print(frame(millis, status, spinner));
        out.flush();
    }

    private synchronized void drawAvatar(int index) {
        if (avatars == null || index == avatarIndex) return;
        out.print("\0337");
        // Clear only the avatar cells so transparent pixels leave no trails.
        for (int row = 1; row <= 15; row++) {
            out.print("\033[" + row + ";1H\033[33X");
        }
        out.print("\033[H" + avatars[index] + "\0338");
        avatarIndex = index;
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
