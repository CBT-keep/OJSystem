package com.oj.common.mq;

public final class MqConstants {

    public static final String JUDGE_EXCHANGE = "oj.judge.exchange";
    public static final String JUDGE_DLX = "oj.judge.dlx";

    public static final String JUDGE_REQUEST_QUEUE = "judge.request";
    public static final String JUDGE_REQUEST_ROUTING_KEY = "judge.request";
    public static final String JUDGE_REQUEST_RETRY_QUEUE = "judge.request.retry";
    public static final String JUDGE_REQUEST_RETRY_ROUTING_KEY = "judge.request.retry";
    public static final String JUDGE_REQUEST_DLQ = "judge.request.dlq";
    public static final String JUDGE_REQUEST_DLQ_ROUTING_KEY = "judge.request.dlq";

    public static final String JUDGE_RESULT_QUEUE = "judge.result";
    public static final String JUDGE_RESULT_ROUTING_KEY = "judge.result";
    public static final String JUDGE_RESULT_RETRY_QUEUE = "judge.result.retry";
    public static final String JUDGE_RESULT_RETRY_ROUTING_KEY = "judge.result.retry";
    public static final String JUDGE_RESULT_DLQ = "judge.result.dlq";
    public static final String JUDGE_RESULT_DLQ_ROUTING_KEY = "judge.result.dlq";

    public static final long JUDGE_RETRY_TTL_MS = 10_000L;
    public static final int JUDGE_MAX_RETRIES = 3;

    private MqConstants() {
    }
}
