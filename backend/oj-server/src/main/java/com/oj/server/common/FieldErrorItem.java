package com.oj.server.common;

/**
 * 字段错误项
 * @param field 字段名
 * @param message 错误信息
 */
public record FieldErrorItem(String field, String message) {
}
