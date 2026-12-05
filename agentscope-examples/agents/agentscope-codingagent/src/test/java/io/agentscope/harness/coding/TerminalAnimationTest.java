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
    private static final String[] BANNER_LINES = {
        "▄████▄  ▄████▄  ██  ██  ██  ██  ██  ▄█  ██████",
        "██  ██  ██  ██  ▀█▄▄█▀  ██  ██  ██▄█▀     ██",
        "██████  ██  ██    ██    ██  ██  ████      ██",
        "██  ██  ██  ██    ██    ██  ██  ██▀█▄     ██",
        "██  ██  ▀████▀    ██    ▀████▀  ██  ▀█  ██████",
        "",
        "✦ 苍雪   ● 在线"
    };

    @Test
    void utf8ConsoleReceivesAllStarsEvenWhenJvmOutputUsesGbk() {
        var bytes = new ByteArrayOutputStream();
        var legacy = new PrintStream(bytes, true, java.nio.charset.Charset.forName("GBK"));
        var out = TerminalAnimation.consoleOutput(legacy, 65001);
        for (int i = 0; i < 6; i++) out.print(TerminalAnimation.frame(100L * i, "等待模型响应"));
        String output = bytes.toString(StandardCharsets.UTF_8);
        for (char star : "✶✢✻✽✦✧".toCharArray()) assertTrue(output.contains(star + " 等待模型响应"));
        assertEquals(legacy, TerminalAnimation.consoleOutput(legacy, 936));
    }

    @Test
    void sixelSkipsTransparentPixelsAndCompressesRuns() {
        var image =
                new java.awt.image.BufferedImage(6, 7, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for (int x = 1; x < 6; x++) image.setRGB(x, 0, 0xffff0000);
        image.setRGB(0, 6, 0xffff0000);
        image.setRGB(1, 6, 0x7f00ff00);
        image.setRGB(2, 6, 0x0000ff00);
        image.setRGB(1, 0, 0x80ff0000);
        assertEquals(
                "\033P0;1;0q\"1;1;6;7#0;2;100;0;0#0?!5@-#0@\033\\", SixelEncoder.encode(image));
    }

    @Test
    void sixelBannerDrawsImageBeforeWelcome() throws Exception {
        var bytes = new ByteArrayOutputStream();
        var terminal =
                new TerminalAnimation(
                        new PrintStream(bytes, true, StandardCharsets.UTF_8), true, true);
        terminal.banner();
        String output = bytes.toString(StandardCharsets.UTF_8);
        assertTrue(output.contains("\033P0;1;0q\"1;1;240;240"));
        String[] frames = new String[6];
        for (int i = 0; i < frames.length; i++) {
            frames[i] =
                    SixelEncoder.encode(
                            javax.imageio.ImageIO.read(
                                    TerminalAnimation.class.getResource("logo-" + i + ".png")));
            assertTrue(frames[i].startsWith("\033P0;1;0q\"1;1;240;240"));
        }
        assertTrue(output.startsWith("\033[2J\033[H" + frames[0]));
        assertTrue(output.contains("\033[7;34H\033[38;5;111m▄▀█ █▀█ █▄█ █ █ █▄▀ █"));
        assertTrue(output.contains("\033[8;34H\033[38;5;111m█▀█ █▄█  █  █▄█ █ █ █"));
        assertEquals(output.indexOf("\033P"), output.lastIndexOf("\033P"));
        bytes.reset();
        Runnable stop = terminal.startThinking();
        try {
            terminal.updateStatus("tool running");
            long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(6);
            while (!bytes.toString(StandardCharsets.UTF_8).contains(frames[5])
                    && System.nanoTime() < deadline) {
                Thread.sleep(50);
            }
        } finally {
            stop.run();
        }
        String thinking = bytes.toString(StandardCharsets.UTF_8);
        assertTrue(thinking.contains("tool running"));
        assertTrue(thinking.endsWith(TerminalAnimation.CLEAR));
        int position = 0;
        for (int i : new int[] {1, 2, 3, 4, 5, 0}) {
            int next = thinking.indexOf("\033[H" + frames[i] + "\0338", position);
            assertTrue(next >= position, "Missing avatar frame " + i);
            position = next + frames[i].length();
        }
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledOnOs(org.junit.jupiter.api.condition.OS.WINDOWS)
    void inheritedWindowsTerminalSessionWithPipedOutputIsPlain() throws Exception {
        var probe =
                new ProcessBuilder(
                        java.nio.file.Path.of(System.getProperty("java.home"), "bin", "java.exe")
                                .toString(),
                        "-cp",
                        System.getProperty("java.class.path"),
                        TerminalProbe.class.getName());
        probe.environment().put("WT_SESSION", "test-session");
        var child = probe.start();
        try {
            assertTrue(child.waitFor(20, java.util.concurrent.TimeUnit.SECONDS));
            assertEquals(0, child.exitValue());
            assertEquals(
                    "false",
                    new String(child.getInputStream().readAllBytes(), StandardCharsets.US_ASCII));
        } finally {
            child.destroyForcibly();
        }
    }

    public static class TerminalProbe {
        public static void main(String[] args) throws Exception {
            System.out.print(TerminalAnimation.isInteractive());
        }
    }

    @Test
    void windowsEnablesSixelForTerminalSessionOrExplicitOptIn() {
        assertTrue(
                TerminalAnimation.supportsSixel(java.util.Map.of("WT_SESSION", "session"), true));
        assertTrue(
                TerminalAnimation.supportsSixel(
                        java.util.Map.of("AGENTSCOPE_CLI_SIXEL", "true"), true));
        org.junit.jupiter.api.Assertions.assertFalse(
                TerminalAnimation.supportsSixel(java.util.Map.of(), true));
    }

    @Test
    void greetingFramesShareCanvas() throws Exception {
        for (int i = 0; i < 6; i++) {
            var frame =
                    javax.imageio.ImageIO.read(
                            TerminalAnimation.class.getResource("logo-" + i + ".png"));
            assertEquals(240, frame.getWidth());
            assertEquals(240, frame.getHeight());
            assertEquals(0, frame.getRGB(0, 0) >>> 24);
            assertEquals(255, frame.getRGB(120, 120) >>> 24);
        }
    }

    @Test
    void legacyWindowsCodePageKeepsDistinctSpinnerFrames() {
        assertEquals("✶✢✻✽✦✧", TerminalAnimation.spinnerFor(StandardCharsets.UTF_8));
        assertEquals(
                "|/-\\", TerminalAnimation.spinnerFor(java.nio.charset.Charset.forName("GBK")));
    }

    @Test
    void timerFlushesRotatedFramesWhileWaiting() throws Exception {
        var bytes = new ByteArrayOutputStream();
        var rotated = new java.util.concurrent.CountDownLatch(1);
        var out =
                new PrintStream(bytes, false, StandardCharsets.UTF_8) {
                    @Override
                    public void flush() {
                        super.flush();
                        if (bytes.toString(StandardCharsets.UTF_8)
                                .matches("(?s).*[✢✻✽✦✧] 等待模型响应.*")) {
                            rotated.countDown();
                        }
                    }
                };
        Runnable stop = new TerminalAnimation(out, true, true).startThinking();
        try {
            assertTrue(rotated.await(5, java.util.concurrent.TimeUnit.SECONDS));
        } finally {
            stop.run();
        }
        String output = bytes.toString(StandardCharsets.UTF_8);
        assertTrue(output.endsWith(TerminalAnimation.CLEAR));
        org.junit.jupiter.api.Assertions.assertFalse(output.contains("\033P"));
    }

    @Test
    void framesRotateAndShowElapsedTenths() {
        assertTrue(TerminalAnimation.frame(0, "思考中").contains("✶ 思考中"));
        assertTrue(TerminalAnimation.frame(600, "思考中").contains("\033[38;5;51m✶ 思考中"));
        assertTrue(TerminalAnimation.frame(1499, "等待响应").endsWith("(1.4s)"));
        assertTrue(TerminalAnimation.frame(1500, "梳理思路中").contains("✽ 梳理思路中"));
    }

    @Test
    void redirectedOutputIsPlain() throws Exception {
        var bytes = new ByteArrayOutputStream();
        var terminal =
                new TerminalAnimation(new PrintStream(bytes, true, StandardCharsets.UTF_8), false);
        terminal.banner();
        terminal.startThinking().run();
        assertEquals(
                "Aoyuki · AgentScope Coding Agent" + System.lineSeparator(),
                bytes.toString(StandardCharsets.UTF_8));
    }

    @Test
    void foregroundBannerKeepsTerminalBackground() throws Exception {
        var bytes = new ByteArrayOutputStream();
        var terminal =
                new TerminalAnimation(
                        new PrintStream(bytes, true, StandardCharsets.UTF_8), true, false);
        terminal.banner();
        String output = bytes.toString(StandardCharsets.UTF_8);
        assertTrue(output.contains("\u001B[38;2;"));
        org.junit.jupiter.api.Assertions.assertFalse(output.contains("\u001B[48;"));
        org.junit.jupiter.api.Assertions.assertFalse(output.contains("\033P"));
        assertTrue(output.contains("▄"));
        assertTrue(output.contains("▀"));
        assertTrue(output.startsWith("\u001B[0m"));
        var lines = output.replaceAll("\u001B\\[[0-9;]*m", "").lines().toList();
        assertEquals(16, lines.size());
        for (int i = 0; i < BANNER_LINES.length; i++) {
            assertEquals(BANNER_LINES[i], lines.get(4 + i).substring(35));
        }
        assertEquals(7, lines.stream().filter(line -> line.length() > 32).count());
    }

    @Test
    void stoppingClearsLineAndPreservesInterrupt() {
        var bytes = new ByteArrayOutputStream();
        var terminal =
                new TerminalAnimation(
                        new PrintStream(bytes, true, StandardCharsets.UTF_8), true, false);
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
