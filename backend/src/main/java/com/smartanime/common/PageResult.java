package com.smartanime.common;

import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 分页响应体，对应规格文档中 data 形如 { "total", "page", "size", "list" } 的约定。
 *
 * <p>没有复用 MyBatis-Plus 的 IPage 直接返回，是因为 IPage 的 JSON 结构里混入了
 * orders/optimizeCountSql 等内部字段，会把契约暴露成实现细节。</p>
 *
 * @param <T> 列表元素类型
 */
@Data
public class PageResult<T> implements Serializable {

    /** 总条数 */
    private long total;

    /** 当前页码，从 1 开始 */
    private long page;

    /** 每页条数 */
    private long size;

    /** 当前页数据 */
    private List<T> list;

    public PageResult() {
    }

    public PageResult(long total, long page, long size, List<T> list) {
        this.total = total;
        this.page = page;
        this.size = size;
        this.list = list;
    }

    public static <T> PageResult<T> of(long total, long page, long size, List<T> list) {
        return new PageResult<>(total, page, size, list);
    }
}
