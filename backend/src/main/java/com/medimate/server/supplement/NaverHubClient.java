package com.medimate.server.supplement;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * NAVER API HUB 호출 (앱 설계문서 8-11). 쇼핑 검색 API는 2026-07-31에 종료되어 쓰지 않는다.
 * - 쇼핑인사이트: 쇼핑 분야 안에서 키워드별 클릭 비율 (인기도 순위에 쓴다)
 * - 이미지 검색: 제품 사진
 * 키와 요청 주소는 로그에 남기지 않는다.
 */
@Component
public class NaverHubClient {

    /** 쇼핑인사이트 한 번에 비교할 수 있는 키워드 수 */
    public static final int MAX_KEYWORDS = 5;

    public record Image(String thumbnail, String link) {
    }

    /** 일시 장애 또는 설정 없음 */
    public static class UnavailableException extends RuntimeException {
        public UnavailableException(String message) {
            super(message);
        }
    }

    private static final Logger log = LoggerFactory.getLogger(NaverHubClient.class);

    private final RestClient http;
    private final ObjectMapper mapper;
    private final String id;
    private final String secret;
    private final String base;

    public NaverHubClient(NaverProperties props, ObjectMapper mapper) {
        this.mapper = mapper;
        this.id = props.resolvedId();
        this.secret = props.resolvedSecret();
        this.base = props.resolvedBaseUrl();
        var factory = new JdkClientHttpRequestFactory();
        factory.setReadTimeout(Duration.ofSeconds(6));
        this.http = RestClient.builder().requestFactory(factory).build();
        if (!isConfigured()) {
            log.info("NAVER API HUB 키가 없어 영양제 제품 조회를 끕니다 (NAVER_CLIENT_ID, NAVER_CLIENT_SECRET)");
        }
    }

    public boolean isConfigured() {
        return id != null && secret != null;
    }

    /**
     * 쇼핑인사이트 "분야 내 키워드별 트렌드". 키워드(최대 5개)마다 기간 전체 비율의 합을 돌려준다.
     * 비율은 이 요청 안에서 가장 많이 클릭된 키워드·기간을 100으로 둔 상대값이라, 요청끼리 비교하려면 같은 기준 키워드를 함께 넣는다.
     */
    public Map<String, Double> keywordClicks(String categoryId, List<String> keywords, LocalDate from, LocalDate to) {
        if (keywords.isEmpty() || keywords.size() > MAX_KEYWORDS) {
            throw new IllegalArgumentException("키워드는 1~" + MAX_KEYWORDS + "개");
        }
        List<Map<String, Object>> keywordParams = new ArrayList<>();
        for (String k : keywords) {
            keywordParams.add(Map.of("name", k, "param", List.of(k)));
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("startDate", from.toString());
        body.put("endDate", to.toString());
        body.put("timeUnit", "month");
        body.put("category", categoryId);
        body.put("keyword", keywordParams);
        JsonNode root = post("/shopping/v1/category/keywords", body);
        Map<String, Double> sums = new LinkedHashMap<>();
        for (String k : keywords) {
            sums.put(k, 0.0);
        }
        for (JsonNode result : root.path("results")) {
            double sum = 0;
            for (JsonNode point : result.path("data")) {
                sum += point.path("ratio").asDouble(0);
            }
            sums.put(result.path("title").asText(), sum);
        }
        return sums;
    }

    /** 이미지 검색 첫 결과. 없으면 null */
    public Image firstImage(String query) {
        JsonNode items = get("/search/v1/image", query, 1).path("items");
        if (!items.isArray() || items.isEmpty()) {
            return null;
        }
        JsonNode first = items.get(0);
        return new Image(https(first.path("thumbnail").asText("")), https(first.path("link").asText("")));
    }

    private JsonNode get(String path, String query, int display) {
        URI uri = URI.create(base + path + "?query=" + URLEncoder.encode(query, StandardCharsets.UTF_8)
                + "&display=" + display + "&start=1&sort=sim");
        return send(() -> http.get().uri(uri).headers(h -> {
            h.set("X-NCP-APIGW-API-KEY-ID", id);
            h.set("X-NCP-APIGW-API-KEY", secret);
        }).retrieve().body(byte[].class), path);
    }

    private JsonNode post(String path, Map<String, Object> body) {
        return send(() -> http.post().uri(URI.create(base + path)).contentType(MediaType.APPLICATION_JSON)
                .headers(h -> {
                    h.set("X-NCP-APIGW-API-KEY-ID", id);
                    h.set("X-NCP-APIGW-API-KEY", secret);
                }).body(body).retrieve().body(byte[].class), path);
    }

    private JsonNode send(java.util.function.Supplier<byte[]> call, String path) {
        if (!isConfigured()) {
            throw new UnavailableException("NAVER API HUB 키 없음");
        }
        RuntimeException last = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                byte[] raw = call.get();
                return mapper.readTree(raw == null ? new byte[0] : raw);
            } catch (RuntimeException e) {
                last = e;
            } catch (java.io.IOException e) {
                throw new UnavailableException("NAVER API HUB 응답 해석 실패: " + path);
            }
        }
        // 예외 메시지에 헤더나 주소가 들 수 있어 클래스 이름만 남긴다
        log.warn("NAVER API HUB 호출 실패 {}: {}", path, last.getClass().getSimpleName());
        throw new UnavailableException("NAVER API HUB 호출 실패: " + path);
    }

    /** 안드로이드는 http 이미지를 막으므로 https로 바꾼다 (네이버 이미지 서버는 https도 받는다) */
    static String https(String url) {
        return url.startsWith("http://") ? "https://" + url.substring("http://".length()) : url;
    }
}
