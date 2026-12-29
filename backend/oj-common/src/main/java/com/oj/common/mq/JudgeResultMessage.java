package com.oj.common.mq;

import com.oj.common.enums.CaseStatus;
import com.oj.common.enums.SubmissionStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

public record JudgeResultMessage(
        @NotNull Long submissionId,
        @NotNull Integer rejudgeSeq,
        @NotNull SubmissionStatus status,
        Integer timeMs,
        Integer memoryKb,
        @Size(max = 8192) String errorMessage,
        @NotBlank String traceId,
        Long finishedAt,
        @NotNull List<@Valid CaseResult> cases) {

    public record CaseResult(
            @NotNull Integer caseIndex,
            @NotNull CaseStatus status,
            @NotNull Integer timeMs,
            @NotNull Integer memoryKb) {
    }
}
