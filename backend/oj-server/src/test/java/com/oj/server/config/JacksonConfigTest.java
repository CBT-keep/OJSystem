package com.oj.server.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.json.JsonTest;
import org.springframework.context.annotation.Import;

@JsonTest
@Import(JacksonConfig.class)
class JacksonConfigTest {

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void serializesAndDeserializesLocalDateTimeWithProjectFormat() throws Exception {
        TimePayload payload = new TimePayload(LocalDateTime.of(2026, 12, 27, 16, 30, 5, 123_000_000));

        String json = objectMapper.writeValueAsString(payload);
        assertEquals("{\"createdAt\":\"2026-12-27 16:30:05\"}", json);

        TimePayload parsed = objectMapper.readValue(json, TimePayload.class);
        assertEquals(LocalDateTime.of(2026, 12, 27, 16, 30, 5), parsed.createdAt());
    }

    record TimePayload(LocalDateTime createdAt) {
    }
}
