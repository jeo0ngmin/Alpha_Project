package com.medimate.server.supplement;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.medimate.server.common.Times;

/**
 * 고민 → 식약처 인정 기능성이 확인된 인기 제품 3개 (앱 설계문서 8-11).
 * 1) 고민 검색어(예: 위 건강 → "위")로 식약처 건강기능식품 목록에서 제품명에 그 말이 든 제품을 받고 브랜드를 뽑는다.
 * 2) 네이버 쇼핑인사이트 클릭량으로 브랜드 순위를 매긴다.
 * 3) 위에서부터 식약처 상세의 인정 기능성 문구에 그 고민의 기능성이 있는 제품만 남긴다 (ProductCheck).
 *    드시는 것이 있으면(avoid) 원료 이름이 모두 적혀 있고 겹치지 않는 제품만 남긴다.
 * 4) 남은 3개에 사진(이미지 검색)과 네이버 검색 주소를 붙인다.
 * 제품 목록·순위·상세·사진은 자주 바뀌지 않아 7일 동안 메모리에 둔다 (쇼핑인사이트 하루 호출 한도를 아끼려고).
 */
@Service
public class SupplementProductService {

    /** 쇼핑인사이트 분야: 식품 (건강식품 포함) */
    static final String CATEGORY_FOOD = "50000006";
    static final int TOP = 3;
    static final Duration CACHE = Duration.ofDays(7);
    /** 순위에 쓰는 클릭 기간: 어제까지 90일 */
    static final int PERIOD_DAYS = 90;
    /** 한 브랜드에서 기능성을 확인해 볼 제품 수 (최근 신고 순) */
    static final int PER_BRAND = 3;
    /** 한 요청에서 상세를 조회할 최대 수. 첫 조회가 너무 느려지지 않게 끊는다 */
    static final int MAX_DETAILS = 40;

    public record Product(int rank, String name, String company, String concern, String imageUrl, String naverSearchUrl) {
    }

    public record Result(String basis, LocalDate from, LocalDate to, List<Product> items) {
    }

    private static final Logger log = LoggerFactory.getLogger(SupplementProductService.class);

    private final NaverHubClient naver;
    private final HealthFoodClient healthFood;
    private final Map<String, Cached<?>> cache = new ConcurrentHashMap<>();

    private record Cached<T>(T value, Instant at) {
    }

    /** 고른 제품과 그 순위 점수 */
    private record Pick(PopularityRanker.Ranked ranked, HealthFoodClient.Product product) {
    }

    public SupplementProductService(NaverHubClient naver, HealthFoodClient healthFood) {
        this.naver = naver;
        this.healthFood = healthFood;
    }

    public boolean isConfigured() {
        return naver.isConfigured() && healthFood.isConfigured();
    }

    /**
     * @param concerns 고민 (예: 위 건강, 눈 건강)
     * @param avoid    사용자가 드시는 것 (성분·약·제품 이름). 비어 있지 않으면 엄격 모드
     * 호출 실패면 NaverHubClient.UnavailableException
     */
    public Result topProducts(List<String> concerns, List<String> avoid) {
        LocalDate to = Times.today().minusDays(1);
        LocalDate from = to.minusDays(PERIOD_DAYS - 1L);
        List<PopularityRanker.Ranked> all = new ArrayList<>();
        for (String concern : concerns) {
            for (String term : ProductCheck.concern(concern).searchWords()) {
                List<PopularityRanker.Brand> brands = cached("brands:" + term,
                        () -> PopularityRanker.brands(term, healthFood.byName(term)));
                Map<String, Double> scores = cached("scores:" + term + ":" + to, () -> score(brands, from, to));
                for (PopularityRanker.Brand b : brands) {
                    all.add(new PopularityRanker.Ranked(b, concern, scores.getOrDefault(b.keyword(), 0.0)));
                }
            }
        }
        List<Pick> picks = pick(PopularityRanker.candidates(all), avoid);
        picks.sort(Comparator.comparingDouble((Pick p) -> p.ranked().score()).reversed());
        List<Product> items = new ArrayList<>();
        int rank = 1;
        for (Pick p : picks) {
            items.add(describe(rank++, p));
        }
        return new Result("naver_shopping_insight_clicks+mfds_function", from, to, items);
    }

    /**
     * 인기 순서대로 기능성을 확인해 TOP개를 고른다. 한 고민이 다 차지하지 않도록 먼저 고민마다 하나씩 넣고 나머지를 채운다.
     * 같은 제품은 한 번만 넣는다.
     */
    private List<Pick> pick(List<PopularityRanker.Ranked> candidates, List<String> avoid) {
        boolean strict = !avoid.isEmpty();
        int[] budget = {MAX_DETAILS};
        Map<String, Optional<HealthFoodClient.Product>> checked = new LinkedHashMap<>();
        List<Pick> picks = new ArrayList<>();
        Set<String> names = new HashSet<>();
        Set<String> groups = new HashSet<>();
        for (boolean firstPass : new boolean[]{true, false}) {
            for (PopularityRanker.Ranked r : candidates) {
                if (picks.size() >= TOP) {
                    return picks;
                }
                if (firstPass && groups.contains(r.group())) {
                    continue;
                }
                Optional<HealthFoodClient.Product> ok = checked.computeIfAbsent(r.brand().name() + "|" + r.group(),
                        k -> verified(r, strict, avoid, budget));
                if (ok.isPresent() && names.add(ok.get().name())) {
                    groups.add(r.group());
                    picks.add(new Pick(r, ok.get()));
                }
            }
        }
        return picks;
    }

    /** 이 브랜드에서 최근 신고 순으로 기능성(과 엄격 모드 조건)이 맞는 첫 제품 */
    private Optional<HealthFoodClient.Product> verified(PopularityRanker.Ranked r, boolean strict, List<String> avoid,
                                                        int[] budget) {
        ProductCheck.Concern concern = ProductCheck.concern(r.group());
        List<HealthFoodClient.Product> products = r.brand().products();
        for (HealthFoodClient.Product p : products.subList(0, Math.min(PER_BRAND, products.size()))) {
            if (budget[0]-- <= 0) {
                return Optional.empty();
            }
            Optional<HealthFoodClient.Detail> d;
            try {
                d = cached("detail:" + p.statementNo(), () -> Optional.ofNullable(healthFood.detail(p)));
            } catch (NaverHubClient.UnavailableException e) {
                continue; // 상세 조회 실패는 그 제품만 건너뛴다 (캐시하지 않아 다음 요청에서 다시 본다)
            }
            if (d.isPresent() && ProductCheck.hasFunction(concern, d.get().function())
                    && ProductCheck.allowed(strict, avoid, p.name(), d.get().function(), d.get().standard())) {
                return Optional.of(p);
            }
        }
        return Optional.empty();
    }

    /** 브랜드 키워드를 4개씩 기준 키워드와 함께 쇼핑인사이트에 넣는다 */
    private Map<String, Double> score(List<PopularityRanker.Brand> brands, LocalDate from, LocalDate to) {
        Map<String, Double> scores = new LinkedHashMap<>();
        for (int i = 0; i < brands.size(); i += PopularityRanker.PER_BATCH) {
            List<String> keywords = new ArrayList<>();
            keywords.add(PopularityRanker.ANCHOR);
            for (PopularityRanker.Brand b : brands.subList(i, Math.min(i + PopularityRanker.PER_BATCH, brands.size()))) {
                keywords.add(b.keyword());
            }
            scores.putAll(PopularityRanker.scores(naver.keywordClicks(CATEGORY_FOOD, keywords, from, to)));
        }
        return scores;
    }

    private Product describe(int rank, Pick pick) {
        HealthFoodClient.Product p = pick.product();
        String name = p.name();
        NaverHubClient.Image image = cached("image:" + name, () -> firstImage(name, pick.ranked().brand().keyword()));
        return new Product(rank, name, p.company(), pick.ranked().group(),
                image == null ? null : image.thumbnail(),
                "https://m.search.naver.com/search.naver?query=" + encode(name));
    }

    /** 제품명으로 사진이 없으면 브랜드 키워드로 한 번 더 찾는다. 실패해도 사진 없이 보낸다 */
    private NaverHubClient.Image firstImage(String name, String brandKeyword) {
        try {
            NaverHubClient.Image image = naver.firstImage(name);
            return image != null ? image : naver.firstImage(brandKeyword);
        } catch (NaverHubClient.UnavailableException e) {
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private <T> T cached(String key, Supplier<T> load) {
        Cached<?> hit = cache.get(key);
        Instant now = Times.now();
        if (hit != null && now.isBefore(hit.at().plus(CACHE))) {
            return (T) hit.value();
        }
        T value = load.get();
        cache.put(key, new Cached<>(value, now));
        if (cache.size() > 20_000) {
            cache.entrySet().removeIf(e -> now.isAfter(e.getValue().at().plus(CACHE)));
            log.debug("제품 캐시 정리");
        }
        return value;
    }

    private static String encode(String text) {
        return URLEncoder.encode(text, StandardCharsets.UTF_8);
    }
}
