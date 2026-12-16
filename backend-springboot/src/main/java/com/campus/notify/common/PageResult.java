package com.campus.notify.common;

import lombok.Data;

import java.util.List;

/** 分页返回结构, 前端表格直接使用 */
@Data
public class PageResult<T> {
    private List<T> list;
    private long total;
    private int page;
    private int size;

    public PageResult(List<T> list, long total, int page, int size) {
        this.list = list;
        this.total = total;
        this.page = page;
        this.size = size;
    }
}
