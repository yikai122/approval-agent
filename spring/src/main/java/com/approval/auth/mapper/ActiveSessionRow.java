package com.approval.auth.mapper;

import lombok.Data;

import java.time.OffsetDateTime;

@Data
public class ActiveSessionRow {

    private String uuid;
    private Long userId;
    private String username;
    private String ip;
    private String userAgent;
    private OffsetDateTime loginTime;
    private OffsetDateTime lastAccessTime;
    private OffsetDateTime expiresTime;
}
