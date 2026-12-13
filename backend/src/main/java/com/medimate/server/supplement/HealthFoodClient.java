package com.medimate.server.supplement;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.medimate.server.common.MedimateProperties;
import com.medimate.server.pill.MfdsClient;

/**
 * 식약처 건강기능식품정보 (HtfsInfoService03, 앱 설계문서 8-11).
 * 목록(getHtfsList01)은 제품명에 검색어가 들어간 신고 제품을 모두 받고, 상세(getHtfsItem01)는 인정 기능성 문구를 받는다. 키는 e약은요와 같은 공공데이터포털 키를 쓰고 로그에 남기지 않는다.
 * 응답 필드는 2026-12-06 실제 응답으로 맞췄다: PRDUCT(제품명), ENTRPS(업체), STTEMNT_NO(신고번호), REGIST_DT(등록일 yyyyMMdd),
 * 상세의 MAIN_FNCTN(인정 기능성), BASE_STANDARD(기준 규격). 상세는 신고번호로는 걸러지지 않아 제품명(Prduct)으로 찾고 신고번호로 맞춘다.
 */
@Component
public class HealthFoodClient {

    public record Product(String name, String company, String statementNo, String registDate) {
    }

    /** 인정 기능성(MAIN_FNCTN)과 기준 규격(BASE_STANDARD) */
    public record Detail(String function, String standard) {
    }

    private static final Logger log = LoggerFactory.getLogger(HealthFoodClient.class);
    private static final String BASE = "https://apis.data.go.kr/1471000/HtfsInfoService03/getHtfsList01";
    private static final String ITEM = "https://apis.data.go.kr/1471000/HtfsInfoService03/getHtfsItem01";
    /** 같은 이름의 제품이 여러 개일 때 받을 상세 수 */
    static final int DETAIL_ROWS = 20;
    static final int PAGE_SIZE = 100;
    /** 한 검색어에서 받을 최대 쪽 수. 비타민C처럼 제품이 아주 많은 성분도 이 안에서 끊는다 */
    static final int MAX_PAGES = 30;

    private final RestClient http;
    private final ObjectMapper mapper;
    private final String serviceKey;
    private final String baseUrl;

    public HealthFoodClient(MedimateProperties props, ObjectMapper mapper) {
        this.mapper = mapper;
        this.serviceKey = props.mfds() == null ? null : MfdsClient.resolveKey(props.mfds());
        this.baseUrl = BASE;
        var factory = new JdkClientHttpRequestFactory();
        factory.setReadTimeout(Duration.ofSeconds(8));
        this.http = RestClient.builder().requestFactory(factory).build();
    }

    public boolean isConfigured() {
        return serviceKey != null;
    }

    /** 제품명에 term이 들어간 제품 전부 (최대 MAX_PAGES쪽). 호출 실패면 NaverHubClient와 같은 UnavailableException */
    public List<Product> byName(String term) {
        if (!isConfigured()) {
            throw new NaverHubClient.UnavailableException("공공데이터포털 키 없음");
        }
        List<Product> products = new ArrayList<>();
        int pages = 1;
        for (int page = 1; page <= pages && page <= MAX_PAGES; page++) {
            JsonNode body = fetch(baseUrl, term, page, PAGE_SIZE);
            if (page == 1) {
                int total = body.path("totalCount").asInt(0);
                pages = (total + PAGE_SIZE - 1) / PAGE_SIZE;
            }
            products.addAll(parse(body));
        }
        return products;
    }

    /** 제품의 인정 기능성. 상세가 없으면 null. 호출 실패면 UnavailableException */
    public Detail detail(Product product) {
        if (!isConfigured()) {
            throw new NaverHubClient.UnavailableException("공공데이터포털 키 없음");
        }
        for (JsonNode item : items(fetch(ITEM, product.name(), 1, DETAIL_ROWS))) {
            if (product.statementNo().equals(item.path("STTEMNT_NO").asText("").trim())) {
                return new Detail(item.path("MAIN_FNCTN").asText(""), item.path("BASE_STANDARD").asText(""));
            }
        }
        return null;
    }

    private static List<JsonNode> items(JsonNode body) {
        List<JsonNode> list = new ArrayList<>();
        JsonNode items = body.path("items");
        if (items.has("item")) {
            items = items.get("item");
        }
        for (JsonNode node : items.isArray() ? items : List.of(items)) {
            if (!node.isMissingNode() && !node.isNull()) {
                list.add(node.has("item") ? node.get("item") : node);
            }
        }
        return list;
    }

    static List<Product> parse(JsonNode body) {
        List<Product> products = new ArrayList<>();
        for (JsonNode item : items(body)) {
            String name = item.path("PRDUCT").asText("").trim();
            if (!name.isEmpty()) {
                products.add(new Product(name, item.path("ENTRPS").asText("").trim(),
                        item.path("STTEMNT_NO").asText("").trim(), item.path("REGIST_DT").asText("").trim()));
            }
        }
        return products;
    }

    private JsonNode fetch(String url, String term, int page, int rows) {
        URI uri = URI.create(url + "?serviceKey=" + URLEncoder.encode(serviceKey, StandardCharsets.UTF_8)
                + "&type=json&pageNo=" + page + "&numOfRows=" + rows
                + "&Prduct=" + URLEncoder.encode(term, StandardCharsets.UTF_8));
        RuntimeException last = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                byte[] raw = http.get().uri(uri).retrieve().body(byte[].class);
                JsonNode root = mapper.readTree(raw == null ? "{}" : new String(raw, StandardCharsets.UTF_8));
                return root.path("body");
            } catch (RuntimeException e) {
                last = e; // 메시지에 키가 든 주소가 있을 수 있어 클래스 이름만 남긴다
            } catch (java.io.IOException e) {
                break;
            }
        }
        log.warn("건강기능식품정보 호출 실패: {}", last == null ? "응답 해석 실패" : last.getClass().getSimpleName());
        throw new NaverHubClient.UnavailableException("건강기능식품정보 호출 실패");
    }
}
