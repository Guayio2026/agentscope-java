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
package io.agentscope.harness.coding.tools;

import io.agentscope.core.tool.Tool;
import io.agentscope.core.tool.ToolParam;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public class CurrentTimeTool {
    // EEEE 输出中文星期，VV 保留时区 ID，XXX 显示当时的 UTC 偏移。
    private static final DateTimeFormatter FORMAT =
            DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss EEEE VV (XXX)", Locale.CHINA);

    @Tool(description = "读取运行 Aoyuki 的电脑的当前日期、时间、星期和时区。询问现在几点时使用。")
    public String current_time(
            @ToolParam(
                            name = "timezone",
                            description = "可选时区，例如 Asia/Shanghai 或 Europe/Paris，默认 Asia/Shanghai",
                            required = false)
                    String timezone) {
        String id = timezone == null || timezone.isBlank() ? "Asia/Shanghai" : timezone.strip();
        try {
            // 每次调用都读取系统时钟，再按指定时区显示同一时刻。
            return ZonedDateTime.now(ZoneId.of(id)).format(FORMAT);
        } catch (DateTimeException e) {
            return "无法识别时区 " + id + "，请使用 Asia/Shanghai 这样的时区 ID。";
        }
    }
}
