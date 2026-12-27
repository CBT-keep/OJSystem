package com.oj.server.common;

import java.util.List;

/**
 * 分页结果
 * @param records 分页数据
 * @param total 总条数
 * @param page 当前页
 * @param size 每页大小
 * @param <T> 数据类型
 */
public record PageResult<T>(List<T> records, long total, int page, int size) {

    public static <T> PageResult<T> of(List<T> records, long total, PageQuery query) {
        return new PageResult<>(records, total, query.getPage(), query.getSize());
    }

    public static <T> PageResult<T> of(List<T> records, long total, int page, int size) {
        return new PageResult<>(records, total, page, size);
    }
}
