package com.medimate.server.supplement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

/** 인기도 순위의 순수 로직 (앱 설계문서 8-11). 제품명은 2026-12-06 식약처 실제 응답에서 골랐다 */
class PopularityRankerTest {

    private static HealthFoodClient.Product p(String name, String company, String date) {
        return new HealthFoodClient.Product(name, company, "1", date);
    }

    @Test
    void picksBrandsFromFirstWordAndCompany() {
        List<PopularityRanker.Brand> brands = PopularityRanker.brands("루테인", List.of(
                p("광동 눈 건강엔 루테인", "광동제약(주)", "20200101"),
                p("광동 루테인 플러스", "광동제약(주)", "20240101"),
                p("(구) 눈에좋은 루테인+오메가3", "(주)서흥", "20100101"),
                p("20100 파워루테인 플러스", "(주)알피바이오", "20190101"),
                p("루테인지아잔틴 듀얼", "주식회사 노바렉스2공장", "20220101"),
                p("프리미엄 루테인골드", "(주)서흥", "20230101"),
                p("아이클리어 루테인", "종근당건강(주)", "20210101"),
                p("애터미 루테인(말레이시아수출용)", "콜마비앤에이치(주)", "20250101")));

        List<String> names = brands.stream().map(PopularityRanker.Brand::name).toList();
        // 흔한 첫 단어(눈에좋은, 프리미엄), 성분이 든 단어(파워루테인, 루테인지아잔틴), OEM 제조사(서흥, 알피바이오, 노바렉스)는
        // 브랜드가 아니다. 광동제약·종근당건강은 소비자가 찾는 이름(광동, 종근당)으로 줄인다
        assertEquals(List.of("광동", "아이클리어", "종근당"), names);
        PopularityRanker.Brand kwangdong = brands.get(0);
        assertEquals("광동 루테인", kwangdong.keyword());
        // 대표 제품은 가장 최근에 신고한 것
        assertEquals("광동 루테인 플러스", kwangdong.product().name());
    }

    /** 2026-12-06 첫 실행에서 오메가3 1~3위가 브랜드가 아닌 rTG·알티지·알래스카였다 */
    @Test
    void formsAndOtherIngredientsAreNotBrands() {
        for (String word : new String[]{"rTG", "알티지", "알래스카", "초임계", "식물성", "혈행건강", "루테인", "100억",
                "뼈건강엔", "장케어", "리포좀", "L", "건강엔", "프로폴리스", "노바렉스"}) {
            assertFalse(PopularityRanker.isBrand(word, "오메가3"), word);
        }
        for (String word : new String[]{"애터미", "광동", "여에스더", "고려은단", "종근당"}) {
            assertTrue(PopularityRanker.isBrand(word, "오메가3"), word);
        }
    }

    @Test
    void cleansCompanyNames() {
        assertEquals("고려은단", PopularityRanker.company("고려은단(주)"));
        assertEquals("종근당", PopularityRanker.company("종근당건강(주)"));
        assertEquals("광동", PopularityRanker.company("광동제약(주)"));
        // OEM 제조사는 브랜드로 쓰지 않는다
        assertEquals("", PopularityRanker.company("(주)알피바이오"));
        assertEquals("", PopularityRanker.company("주식회사 노바렉스2공장"));
        assertEquals("", PopularityRanker.company("콜마비앤에이치(주)세종3공장"));
        assertEquals("", PopularityRanker.company("(주)"));
    }

    @Test
    void scoresAgainstAnchor() {
        Map<String, Double> clicks = new LinkedHashMap<>();
        clicks.put(PopularityRanker.ANCHOR, 50.0);
        clicks.put("광동 루테인", 5.0);
        clicks.put("서흥 루테인", 0.0);

        Map<String, Double> scores = PopularityRanker.scores(clicks);
        assertEquals(0.1, scores.get("광동 루테인"), 1e-9);
        assertEquals(0.0, scores.get("서흥 루테인"), 1e-9);
        assertFalse(scores.containsKey(PopularityRanker.ANCHOR));

        clicks.put(PopularityRanker.ANCHOR, 0.0);
        assertTrue(PopularityRanker.scores(clicks).isEmpty());
    }

    private static PopularityRanker.Brand brand(String name, HealthFoodClient.Product product) {
        return new PopularityRanker.Brand(name, name, List.of(product), 1);
    }

    @Test
    void candidatesAreByScoreWithoutZeroOrSameBrand() {
        HealthFoodClient.Product a = p("A 위케어", "a", "1");
        List<PopularityRanker.Ranked> all = List.of(
                new PopularityRanker.Ranked(brand("A", a), "위 건강", 0.2),
                new PopularityRanker.Ranked(brand("A", a), "눈 건강", 0.1),
                new PopularityRanker.Ranked(brand("B", p("B", "b", "1")), "눈 건강", 0.5),
                new PopularityRanker.Ranked(brand("C", p("C", "c", "1")), "위 건강", 0.0));

        assertEquals(List.of("B", "A"),
                PopularityRanker.candidates(all).stream().map(r -> r.brand().name()).toList());
    }
}
