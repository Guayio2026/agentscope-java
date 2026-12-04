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

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class SixelEncoder {
    private SixelEncoder() {}

    static String encode(BufferedImage image) {
        int w = image.getWidth(), h = image.getHeight();
        int[] pixels = image.getRGB(0, 0, w, h, null, 0, w);
        Integer[] samples = new Integer[pixels.length];
        int count = 0;
        for (int pixel : pixels) {
            if ((pixel >>> 24) >= 128) samples[count++] = pixel & 0xffffff;
        }
        List<Integer> palette = new ArrayList<>();
        palette.add(0x0c0c0c); // Reserve register 0 for the opaque raster background.
        if (count > 0) split(samples, 0, count, 7, palette);
        StringBuilder data = new StringBuilder("\033P0;0;0q\"1;1;").append(w).append(';').append(h);
        for (int i = 0; i < palette.size(); i++) {
            data.append('#').append(i).append(";2");
            for (int shift : CHANNELS)
                data.append(';').append((((palette.get(i) >> shift) & 255) * 100 + 127) / 255);
        }
        Map<Integer, Integer> cache = new HashMap<>();
        for (int i = 0; i < pixels.length; i++) {
            int rgb = pixels[i];
            pixels[i] =
                    (rgb >>> 24) < 128
                            ? 0
                            : cache.computeIfAbsent(rgb & 0xffffff, c -> nearest(c, palette));
        }
        for (int y = 0; y < h; y += 6) {
            if (y > 0) data.append('-');
            int[][] masks = new int[palette.size()][w];
            int[] lengths = new int[palette.size()];
            for (int x = 0; x < w; x++) {
                for (int bit = 0; bit < 6 && y + bit < h; bit++) {
                    int color = pixels[(y + bit) * w + x];
                    if (color >= 0) {
                        masks[color][x] |= 1 << bit;
                        lengths[color] = x + 1;
                    }
                }
            }
            boolean first = true;
            for (int color = 0; color < masks.length; color++) {
                if (lengths[color] == 0) continue;
                if (!first) data.append('$');
                first = false;
                data.append('#').append(color);
                for (int x = 0; x < lengths[color]; ) {
                    int end = x + 1;
                    while (end < lengths[color] && masks[color][end] == masks[color][x]) end++;
                    char symbol = (char) (63 + masks[color][x]);
                    if (end - x >= 4) data.append('!').append(end - x).append(symbol);
                    else data.append(String.valueOf(symbol).repeat(end - x));
                    x = end;
                }
            }
        }
        return data.append("\033\\").toString();
    }

    private static final int[] CHANNELS = {16, 8, 0};

    // Split the widest channel at its population median.
    private static void split(
            Integer[] samples, int start, int end, int depth, List<Integer> palette) {
        int widest = 0, channel = 0, mean = 0;
        for (int shift : CHANNELS) {
            int min = 255, max = 0;
            long sum = 0;
            for (int i = start; i < end; i++) {
                int value = (samples[i] >> shift) & 255;
                min = Math.min(min, value);
                max = Math.max(max, value);
                sum += value;
            }
            mean |= (int) (sum / (end - start)) << shift;
            if (max - min > widest) {
                widest = max - min;
                channel = shift;
            }
        }
        if (depth == 0 || widest == 0) {
            if (!palette.contains(mean)) palette.add(mean);
            return;
        }
        int shift = channel;
        Arrays.sort(samples, start, end, Comparator.comparingInt(c -> (c >> shift) & 255));
        int mid = (start + end) >>> 1;
        split(samples, start, mid, depth - 1, palette);
        split(samples, mid, end, depth - 1, palette);
    }

    private static int nearest(int rgb, List<Integer> palette) {
        int best = 0, min = Integer.MAX_VALUE;
        for (int i = 0; i < palette.size(); i++) {
            int candidate = palette.get(i), distance = 0;
            for (int shift : CHANNELS) {
                int delta = ((rgb >> shift) & 255) - ((candidate >> shift) & 255);
                distance += delta * delta;
            }
            if (distance < min) {
                min = distance;
                best = i;
            }
        }
        return best;
    }
}
