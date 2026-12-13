package com.medimate.server.supplement;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * NAVER API HUB(네이버 클라우드 플랫폼) 인증 정보. 앱 설계문서 8-11.
 * 값은 환경변수(NAVER_CLIENT_ID, NAVER_CLIENT_SECRET) 또는 키 파일에서만 읽고, 로그에 남기지 않는다.
 * baseUrl은 시험용으로 바꿀 때만 쓴다.
 */
@ConfigurationProperties("medimate.naver")
public record NaverProperties(String clientId, String clientIdFile, String clientSecret, String clientSecretFile,
                              String baseUrl) {

    public static final String HUB = "https://naverapihub.apigw.ntruss.com";

    public String resolvedId() {
        return value(clientId, clientIdFile);
    }

    public String resolvedSecret() {
        return value(clientSecret, clientSecretFile);
    }

    public String resolvedBaseUrl() {
        return baseUrl == null || baseUrl.isBlank() ? HUB : baseUrl.trim();
    }

    /** 환경변수 값이 우선이고, 없으면 키 파일의 첫 줄(빈 줄·# 줄 제외). 둘 다 없으면 null */
    static String value(String direct, String file) {
        if (direct != null && !direct.isBlank()) {
            return direct.trim();
        }
        if (file == null || file.isBlank()) {
            return null;
        }
        try {
            Path path = Path.of(file);
            if (!Files.isRegularFile(path)) {
                return null;
            }
            for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
                String t = line.replace("﻿", "").trim();
                if (!t.isEmpty() && !t.startsWith("#")) {
                    return t;
                }
            }
        } catch (Exception e) {
            return null;
        }
        return null;
    }
}
