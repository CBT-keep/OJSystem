package com.oj.common.enums;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class EnumValuesTest {

    @Test
    void enumValuesMatchSchemaDoc() {
        assertArrayEquals(new String[]{"STUDENT", "TEACHER", "ADMIN"}, names(Role.values()));
        assertArrayEquals(new String[]{"ACTIVE", "DISABLED"}, names(UserStatus.values()));
        assertArrayEquals(new String[]{"CPP", "JAVA", "PYTHON"}, names(Language.values()));
        assertArrayEquals(new String[]{"EASY", "MEDIUM", "HARD"}, names(Difficulty.values()));
        assertArrayEquals(new String[]{"DRAFT", "PUBLISHED", "ARCHIVED"}, names(ProblemStatus.values()));
        assertArrayEquals(new String[]{"PENDING", "JUDGING", "AC", "WA", "TLE", "MLE", "RE", "CE", "SE"},
                names(SubmissionStatus.values()));
        assertArrayEquals(new String[]{"AC", "WA", "TLE", "MLE", "RE", "SE"}, names(CaseStatus.values()));
    }

    @Test
    void submissionStatusTerminalCheck() {
        assertFalse(SubmissionStatus.PENDING.isTerminal());
        assertFalse(SubmissionStatus.JUDGING.isTerminal());
        for (SubmissionStatus status : SubmissionStatus.values()) {
            if (status != SubmissionStatus.PENDING && status != SubmissionStatus.JUDGING) {
                assertTrue(status.isTerminal(), status.name());
            }
        }
    }

    private static String[] names(Enum<?>[] values) {
        String[] names = new String[values.length];
        for (int i = 0; i < values.length; i++) {
            names[i] = values[i].name();
        }
        return names;
    }
}
