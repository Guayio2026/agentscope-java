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
    void sixelPaintsBackgroundAndCompressesRuns() {
        var image =
                new java.awt.image.BufferedImage(6, 7, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for (int x = 1; x < 6; x++) image.setRGB(x, 0, 0xffff0000);
        image.setRGB(0, 6, 0xffff0000);
        image.setRGB(1, 6, 0x7f00ff00);
        image.setRGB(2, 6, 0x0000ff00);
        image.setRGB(1, 0, 0x80ff0000);
        assertEquals(
                "\033P0;0;0q\"1;1;6;7#0;2;5;5;5#1;2;100;0;0#0~!5}$#1?!5@-#0?!5@$#1@\033\\",
                SixelEncoder.encode(image));
    }

    @Test
    void sixelBannerDrawsImageBeforeWelcome() throws Exception {
        var bytes = new ByteArrayOutputStream();
        var terminal =
                new TerminalAnimation(
                        new PrintStream(bytes, true, StandardCharsets.UTF_8), true, true);
        terminal.banner();
        String output = bytes.toString(StandardCharsets.UTF_8);
        assertTrue(output.contains("\033P0;0;0q\"1;1;240;240"));
        StringBuilder expected = new StringBuilder("\0338\033[4B");
        for (String line : BANNER_LINES) {
            expected.append("\033[34G");
            if (!line.isEmpty()) expected.append("\033[38;5;111m").append(line).append("\033[0m");
            expected.append("\r\n");
        }
        assertTrue(output.contains(expected));
        String firstFrame = output.substring(output.indexOf("\033P"), output.indexOf("\033\\") + 2);
        String restore = "\0337\033[H" + firstFrame + "\0338";
        assertTrue(output.endsWith(restore));
        bytes.reset();
        Runnable stop = terminal.startThinking();
        try {
            String secondFrame =
                    SixelEncoder.encode(
                            javax.imageio.ImageIO.read(
                                    TerminalAnimation.class.getResource("logo-1.png")));
            long deadline = System.nanoTime() + 5_000_000_000L;
            while (!bytes.toString(StandardCharsets.UTF_8).contains(secondFrame)
                    && System.nanoTime() < deadline) {
                Thread.sleep(50);
            }
            assertTrue(bytes.toString(StandardCharsets.UTF_8).contains(secondFrame));
        } finally {
            stop.run();
        }
        assertTrue(
                bytes.toString(StandardCharsets.UTF_8).endsWith(restore + TerminalAnimation.CLEAR));
        bytes.reset();
        terminal.startThinking().run();
        org.junit.jupiter.api.Assertions.assertFalse(
                bytes.toString(StandardCharsets.UTF_8).contains("\033P"));
    }

    @Test
    void idleFramesShareCanvasAndFollowBlinkCadence() throws Exception {
        for (int i = 0; i < 6; i++) {
            var frame =
                    javax.imageio.ImageIO.read(
                            TerminalAnimation.class.getResource("logo-" + i + ".png"));
            assertEquals(240, frame.getWidth());
            assertEquals(240, frame.getHeight());
            assertEquals(0, frame.getRGB(0, 0) >>> 24);
            assertEquals(255, frame.getRGB(120, 120) >>> 24);
        }
        assertEquals(java.util.List.of(0, 1, 0, 1, 2, 3, 4, 5), TerminalAnimation.IDLE_SEQUENCE);
    }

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
                "Aoyuki · AgentScope Coding Agent" + System.lineSeparator(),
                bytes.toString(StandardCharsets.UTF_8));
    }

    @Test
    void interactiveBannerCentersDetailsBesideTrueColorLogo() throws Exception {
        var bytes = new ByteArrayOutputStream();
        var terminal =
                new TerminalAnimation(
                        new PrintStream(bytes, true, StandardCharsets.UTF_8), true, false);
        terminal.banner();
        String output = bytes.toString(StandardCharsets.UTF_8);
        assertTrue(output.contains("\u001B[38;2;"));
        assertTrue(output.contains("\u001B[48;2;"));
        assertTrue(output.contains("▄"));
        assertTrue(output.contains("▀"));
        assertTrue(output.contains("\u001B[0m "));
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
