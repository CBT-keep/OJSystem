package com.oj.common.enums;

public enum SubmissionStatus {
    PENDING,
    JUDGING,
    AC,
    WA,
    TLE,
    MLE,
    RE,
    CE,
    SE;

    public boolean isTerminal() {
        return this != PENDING && this != JUDGING;
    }
}
