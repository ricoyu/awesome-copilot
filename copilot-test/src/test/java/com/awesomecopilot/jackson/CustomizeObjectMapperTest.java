package com.awesomecopilot.jackson;

import tools.jackson.databind.ObjectMapper;
import com.awesomecopilot.common.lang.utils.IOUtils;
import lombok.SneakyThrows;
import org.junit.jupiter.api.Test;

public class CustomizeObjectMapperTest {

    @SneakyThrows
    @Test
    public void test() {
        ObjectMapper objectMapper = new ObjectMapper();
        String tasks = IOUtils.readClassPathFileAsString("tasks.json");
        String value = objectMapper.readValue(tasks, String.class);
        System.out.println(value);
    }
}
