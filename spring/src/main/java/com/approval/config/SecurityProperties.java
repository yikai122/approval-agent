package com.approval.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.List;

@ConfigurationProperties(prefix = "app.security")
public record SecurityProperties(Cors cors, Session session, Bootstrap bootstrap) {

    public record Cors(List<String> allowedOrigins) {
    }

    public record Session(Duration absoluteTimeout) {
    }

    public record Bootstrap(String adminUsername, String adminPassword) {
    }
}
