package com.oj.common.mq;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.oj.common.enums.CaseStatus;
import com.oj.common.enums.Language;
import com.oj.common.enums.SubmissionStatus;
import java.util.List;
import org.junit.jupiter.api.Test;

class MqMessageJsonTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void judgeRequestMessageJsonContract() throws Exception {
        JudgeRequestMessage message = new JudgeRequestMessage(
                1L, 0, 2L, Language.CPP, "trace-1", 1700000000000L);

        String json = objectMapper.writeValueAsString(message);

        assertEquals("{\"submissionId\":1,\"rejudgeSeq\":0,\"testdataId\":2,"
                + "\"language\":\"CPP\",\"traceId\":\"trace-1\",\"publishedAt\":1700000000000}", json);
        assertEquals(message, objectMapper.readValue(json, JudgeRequestMessage.class));
    }

    @Test
    void judgeResultMessageJsonContract() throws Exception {
        JudgeResultMessage message = new JudgeResultMessage(
                10L, 1, SubmissionStatus.AC, 120, 1024, null, "trace-2", 1700000000123L,
                List.of(new JudgeResultMessage.CaseResult(1, CaseStatus.AC, 50, 512)));

        String json = objectMapper.writeValueAsString(message);

        assertEquals("{\"submissionId\":10,\"rejudgeSeq\":1,\"status\":\"AC\",\"timeMs\":120,"
                + "\"memoryKb\":1024,\"errorMessage\":null,\"traceId\":\"trace-2\","
                + "\"finishedAt\":1700000000123,\"cases\":[{\"caseIndex\":1,\"status\":\"AC\","
                + "\"timeMs\":50,\"memoryKb\":512}]}", json);
        assertEquals(message, objectMapper.readValue(json, JudgeResultMessage.class));
    }
}
