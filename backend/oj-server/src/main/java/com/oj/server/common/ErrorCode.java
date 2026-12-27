package com.oj.server.common;

/**
 * 错误码枚举类
 */
public enum ErrorCode {

    BAD_REQUEST(40000, 400, "参数校验失败"),
    UNAUTHORIZED(40100, 401, "未登录或登录凭证无效"),
    LOGIN_FAILED(40101, 401, "用户名或密码错误"),
    ACCOUNT_DISABLED(40102, 401, "账号已被禁用"),
    REFRESH_TOKEN_INVALID(40103, 401, "刷新令牌无效或已过期"),
    OLD_PASSWORD_INCORRECT(40104, 401, "原密码错误"),

    FORBIDDEN(40300, 403, "无操作权限"),
    PASSWORD_CHANGE_REQUIRED(40301, 403, "请先修改密码"),
    WORKER_AUTH_FAILED(40302, 403, "Worker 接口鉴权失败"),

    PROBLEM_NOT_FOUND(40410, 404, "题目不存在或不可见"),
    TESTDATA_NOT_FOUND(40420, 404, "测试数据版本不存在"),
    SUBMISSION_NOT_FOUND(40430, 404, "提交记录不存在或不可见"),
    USER_NOT_FOUND(40440, 404, "用户不存在"),

    USERNAME_EXISTS(40901, 409, "用户名已存在"),
    PROBLEM_NO_ACTIVE_TESTDATA(40910, 409, "题目未配置生效测试包，不能上架"),
    STATUS_NOT_ALLOWED(40911, 409, "当前状态不允许该操作"),
    PROBLEM_NOT_PUBLISHED(40912, 409, "题目非上架状态，不能提交代码"),
    JUDGE_CONTEXT_EXPIRED(40930, 409, "评测任务上下文已过期"),

    PAYLOAD_TOO_LARGE(41300, 413, "上传大小超限"),
    BUSINESS_VALIDATION_FAILED(42200, 422, "业务内容校验失败"),
    LOGIN_RATE_LIMITED(42900, 429, "登录失败次数过多，请稍后重试"),
    SUBMIT_RATE_LIMITED(42901, 429, "提交过于频繁，请稍后重试"),
    INTERNAL_ERROR(50000, 500, "服务器内部错误"),
    SERVICE_UNAVAILABLE(50300, 503, "依赖服务暂时不可用");

    private final int code;
    private final int httpStatus;
    private final String message;

    ErrorCode(int code, int httpStatus, String message) {
        this.code = code;
        this.httpStatus = httpStatus;
        this.message = message;
    }

    public int getCode() {
        return code;
    }

    public int getHttpStatus() {
        return httpStatus;
    }

    public String getMessage() {
        return message;
    }
}
