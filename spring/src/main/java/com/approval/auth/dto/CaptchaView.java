package com.approval.auth.dto;

/**
 * @param image     PNG 的 data URI，可直接给 img 的 src
 * @param expiresIn 有效期（秒）
 */
public record CaptchaView(String image, int expiresIn) {
}
