package com.medimate.server.supplement;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 인기도 순위의 순수 로직 (앱 설계문서 8-11). 네트워크 없이 단위 테스트한다.
 *
 * 쇼핑인사이트는 키워드를 우리가 정해 넣어야 하고 한 번에 5개만 비교한다. 식약처 신고 제품명은 수백~수천 개라
 * 모두 넣을 수 없으므로, 제품명 첫 단어와 업체명에서 "브랜드"를 뽑아 "브랜드 검색어"(예: "광동 루테인", "종근당 위") 키워드로 비교한다.
 * 요청마다 비율의 기준이 다르므로 매번 같은 기준 키워드(ANCHOR)를 함께 넣고, 점수 = 브랜드 클릭 / 기준 클릭으로 맞춘다.
 */
final class PopularityRanker {

    /** 모든 요청에 함께 넣는 기준 키워드. 식품 분야에서 클릭이 꾸준히 많아 0이 되지 않는다 */
    static final String ANCHOR = "영양제";
    /** 한 성분에서 비교할 브랜드 최대 수. 4개씩(기준 1개 포함 5개) 나눠 부르므로 쇼핑인사이트 호출 수는 이 값/4 */
    static final int MAX_BRANDS = 32;
    static final int PER_BATCH = NaverHubClient.MAX_KEYWORDS - 1;

    /**
     * 브랜드로 보지 않는 흔한 첫 단어: 꾸밈말, 제형·원료 형태, 대상. 2026-12-06 식약처 제품명에서 오메가3·루테인·마그네슘·
     * 비타민C·프로바이오틱스·칼슘의 첫 단어 상위 45개를 보고 골랐다.
     */
    static final Set<String> GENERIC = Set.of("프리미엄", "초임계", "식물성", "퓨어", "비건", "키즈", "익스트림", "더", "리얼",
            "슈퍼", "원퍼데이", "프라임", "노르웨이", "알래스카", "남극", "닥터", "데일리", "마시는", "액상", "액티브", "트리플",
            "젖산", "안심", "메가", "올인원", "파워", "바이탈", "지속성", "속편한", "맥스", "영국산", "올바른", "맛있는",
            "활력충전", "이너", "마이크로바이옴", "온가족", "생유산균", "패밀리", "락토", "어린이", "쑥쑥", "우리아이", "츄어블",
            "튼튼", "매일매일", "장용성", "골드", "플러스", "하루", "미니", "듀얼", "울트라", "시니어", "고함량", "순수", "천연",
            "유기농", "국산", "가족", "남성", "여성", "남자", "여자", "임산부", "전립선", "성인건강", "우리", "new", "the", "re;",
            "l", "d", "k2");

    /** 다른 회사 제품을 만들어 주는 제조사(OEM). 소비자가 이 이름으로 찾지 않아 브랜드로 보지 않는다 */
    static final Set<String> OEM = Set.of("노바렉스", "서흥", "콜마비앤에이치", "한국콜마", "코스맥스바이오", "코스맥스엔비티",
            "알피바이오", "한국씨엔에스팜", "비오팜", "대현에벤에셀", "에이치케이바이오텍", "씨엔에스팜");

    /** 첫 단어에 들어 있으면 브랜드가 아닌 말: 성분·원료 형태와 건강 고민 */
    static final List<String> NOT_BRAND_PARTS = List.of("오메가", "루테인", "칼슘", "마그네슘", "비타민", "유산균",
            "프로바이오", "아연", "철분", "콜라겐", "밀크씨슬", "홍삼", "알티지", "rtg", "lutein", "calcium", "omega", "vitamin",
            "magnesium", "리포좀", "메가도스", "프로폴리스", "혈행", "혈당", "항산화", "면역", "피로", "다이어트");

    /** @param products 이 브랜드의 제품, 최근에 신고한 순서 */
    record Brand(String name, String keyword, List<HealthFoodClient.Product> products, int count) {
        /** 대표 제품: 가장 최근에 신고한 것 */
        HealthFoodClient.Product product() {
            return products.get(0);
        }
    }

    /** @param group 이 브랜드를 찾은 고민 (예: 위 건강) */
    record Ranked(Brand brand, String group, double score) {
    }

    private PopularityRanker() {
    }

    /**
     * 제품 목록 → 비교할 브랜드 (제품 수가 많은 순, 최대 MAX_BRANDS).
     * 브랜드마다 제품은 최근에 신고한 순서로 둔다 (기능성 확인을 이 순서로 한다).
     */
    static List<Brand> brands(String term, List<HealthFoodClient.Product> products) {
        Map<String, List<HealthFoodClient.Product>> byBrand = new LinkedHashMap<>();
        for (HealthFoodClient.Product p : products) {
            // 국내에서 살 수 없는 수출용 제품 ("(전량수출용)", "(말레이시아수출용)")
            if (p.name().contains("수출")) {
                continue;
            }
            // 첫 단어와 업체명이 같은 브랜드면 한 번만 센다
            for (String brand : new java.util.LinkedHashSet<>(List.of(firstWord(p.name()), company(p.company())))) {
                if (isBrand(brand, term)) {
                    byBrand.computeIfAbsent(brand, k -> new ArrayList<>()).add(p);
                }
            }
        }
        List<Brand> brands = new ArrayList<>();
        for (Map.Entry<String, List<HealthFoodClient.Product>> e : byBrand.entrySet()) {
            List<HealthFoodClient.Product> latestFirst = new ArrayList<>(e.getValue());
            latestFirst.sort(Comparator.comparing(HealthFoodClient.Product::registDate).reversed());
            brands.add(new Brand(e.getKey(), e.getKey() + " " + term, latestFirst, e.getValue().size()));
        }
        // 제품이 많은 브랜드부터. 같으면 처음 나온 순서
        brands.sort(Comparator.comparingInt(Brand::count).reversed());
        return brands.size() > MAX_BRANDS ? new ArrayList<>(brands.subList(0, MAX_BRANDS)) : brands;
    }

    /** 제품명의 첫 단어. "(구)", 앞의 숫자 코드("20100")는 건너뛴다 */
    static String firstWord(String name) {
        String rest = name.replaceFirst("^\\s*\\(구\\)\\s*", "").trim();
        for (String word : rest.split("\\s+")) {
            String w = word.replaceAll("[\\[\\]()!?,.·]+$", "").replaceAll("^[\\[\\]()]+", "");
            if (!w.isEmpty() && !w.matches("[0-9]+")) {
                return w;
            }
        }
        return "";
    }

    /** 업체명에서 법인 표기와 공장·지점 이름을 뗀다. 예: "(주)알피바이오" → "알피바이오", "주식회사 노바렉스2공장" → "노바렉스" */
    static String company(String company) {
        String c = company.replaceAll("\\(주\\)|㈜|주식회사|\\(유\\)|유한회사|농업회사법인|\\(사\\)", " ")
                .replaceAll("\\([^)]*\\)", " ").trim();
        if (c.isEmpty()) {
            return "";
        }
        String first = c.split("\\s+")[0].replaceAll("[0-9]*(공장|지점|본사|센터)$", "");
        if (OEM.contains(first)) {
            return "";
        }
        // 소비자는 "종근당건강"보다 "종근당"으로 찾는다. 남는 이름이 너무 짧으면 그대로 둔다
        String brand = first.replaceAll("(건강|헬스케어|헬스바이오|제약|바이오)$", "");
        return brand.length() >= 2 ? brand : first;
    }

    static boolean isBrand(String word, String term) {
        if (word.length() < 2 || word.matches("[0-9]+")) {
            return false;
        }
        String w = word.toLowerCase(Locale.ROOT);
        String t = term.toLowerCase(Locale.ROOT);
        if (w.contains(t) || t.contains(w) || GENERIC.contains(w) || OEM.contains(w) || w.matches("[0-9].*")) {
            return false;
        }
        // 부위로 시작하는 말 (눈건강엔, 뼈에, 장케어)
        if (w.startsWith("눈") || w.startsWith("뼈") || w.startsWith("장") || w.startsWith("건강")) {
            return false;
        }
        for (String part : NOT_BRAND_PARTS) {
            if (w.contains(part)) {
                return false;
            }
        }
        return true;
    }

    /** 브랜드 점수 = 브랜드 키워드 클릭 / 같은 요청의 기준 클릭. 기준이 0이면 그 묶음은 점수를 매기지 않는다 */
    static Map<String, Double> scores(Map<String, Double> clicks) {
        Map<String, Double> scores = new LinkedHashMap<>();
        double anchor = clicks.getOrDefault(ANCHOR, 0.0);
        if (anchor <= 0) {
            return scores;
        }
        for (Map.Entry<String, Double> e : clicks.entrySet()) {
            if (!ANCHOR.equals(e.getKey())) {
                scores.put(e.getKey(), e.getValue() / anchor);
            }
        }
        return scores;
    }

    /** 기능성을 확인할 후보: 점수가 높은 순서, 점수가 0인 것과 같은 브랜드는 뺀다 */
    static List<Ranked> candidates(List<Ranked> all) {
        List<Ranked> sorted = new ArrayList<>(all);
        sorted.sort(Comparator.comparingDouble(Ranked::score).reversed());
        List<Ranked> result = new ArrayList<>();
        Set<String> brands = new java.util.HashSet<>();
        for (Ranked r : sorted) {
            if (r.score() > 0 && brands.add(r.brand().name())) {
                result.add(r);
            }
        }
        return result;
    }
}
