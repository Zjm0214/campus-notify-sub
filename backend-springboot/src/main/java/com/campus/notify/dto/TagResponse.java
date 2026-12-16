package com.campus.notify.dto;

import com.campus.notify.entity.Tag;

/** 标签响应 DTO */
public record TagResponse(Long id, String name, String color) {

    public static TagResponse from(Tag tag) {
        if (tag == null) {
            return null;
        }
        return new TagResponse(tag.getId(), tag.getName(), tag.getColor());
    }
}
