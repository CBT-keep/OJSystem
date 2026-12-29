package com.oj.common.mq;

import com.oj.common.enums.Language;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record JudgeRequestMessage(
        @NotNull Long submissionId,
        @NotNull Integer rejudgeSeq,
        @NotNull Long testdataId,
        @NotNull Language language,
        @NotBlank String traceId,
        Long publishedAt) {
}
