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

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import org.junit.jupiter.api.Test;

class CurrentTimeToolTest {

    @Test
    void usesShanghaiByDefaultAndAcceptsAnExplicitZone() {
        CurrentTimeTool tool = new CurrentTimeTool();
        DateTimeFormatter format =
                DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss EEEE VV (XXX)", Locale.CHINA);

        assertEquals(
                ZoneId.of("Asia/Shanghai"),
                ZonedDateTime.parse(tool.current_time(null), format).getZone());
        assertEquals(
                ZoneId.of("UTC"), ZonedDateTime.parse(tool.current_time("UTC"), format).getZone());
    }
}
