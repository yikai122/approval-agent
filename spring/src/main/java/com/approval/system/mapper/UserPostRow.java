package com.approval.system.mapper;

import lombok.Data;

@Data
public class UserPostRow {

    private Long userId;
    private Long postId;
    private String postName;
}
