package com.medimate.server.supplement;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 고민 단어로 찾은 제품을 식약처 상세 정보로 거르는 순수 로직 (앱 설계문서 8-11). 네트워크 없이 단위 테스트한다.
 *
 * 1) 고민마다 제품명 검색어와 기능성 단어를 정한다 (예: 위 건강 → 제품명 "위", 기능성 "위 건강"·"위 점막").
 * 2) 식약처가 인정한 기능성 문구(MAIN_FNCTN)에 그 고민의 기능성 단어가 있어야 추천한다.
 * 3) 사용자가 드시는 것이 있으면(엄격 모드) 기능성 문구에 원료 이름이 모두 적혀 있고, 드시는 것과 겹치지 않는 제품만 남긴다.
 * 기능성 문구의 형태는 2026-12-06 식약처 실제 응답(위·눈·유산균·뼈·칼슘·혈행·면역·피로 검색 제품)을 보고 맞췄다.
 */
final class ProductCheck {

    /** 고민 → 제품명 검색어, 기능성 단어(공백을 뺀 형태). 규칙 표(supplement_rules.json)의 고민 7개 */
    record Concern(List<String> searchWords, List<String> functionWords) {
    }

    static final Map<String, Concern> CONCERNS = Map.of(
            "위 건강", new Concern(List.of("위"), List.of("위건강", "위점막")),
            "눈 건강", new Concern(List.of("눈", "루테인"), List.of("눈건강", "황반", "눈의피로")),
            // "장"은 한 글자라 관계없는 제품명이 너무 많이 걸려 0개가 나왔다
            "장 건강", new Concern(List.of("유산균", "장건강"), List.of("장건강", "배변활동")),
            "뼈 건강", new Concern(List.of("뼈", "칼슘"), List.of("뼈", "골다공증")),
            "혈행 개선", new Concern(List.of("혈행", "오메가3"), List.of("혈행")),
            // "면역과민반응에 의한 피부상태 개선"은 면역 기능성이 아니다
            "면역", new Concern(List.of("면역"), List.of("면역력", "면역기능")),
            // "눈의 피로도 개선"은 피로 개선이 아니다
            "피로", new Concern(List.of("피로", "홍삼"), List.of("피로개선")));

    /** 원료 이름이 아니라 기능성 문구에 붙는 말 */
    private static final List<String> FUNCTION_MARKS = List.of("필요", "도움", "줌", "국문", "영문", "may ");
    /** 원료 이름 최대 길이. "엠에스엠(MSM, Methyl sulfonylmethane, 디메틸설폰)"이 41자 */
    private static final int MAX_NAME = 60;
    private static final Set<String> NOT_MATERIAL = Set.of("기능성내용", "기능성", "일일섭취량", "국문", "영문");
    /** 드시는 것과 같은 원료를 다르게 적은 이름 */
    private static final Map<String, List<String>> SAME = Map.of(
            "오메가3", List.of("오메가3", "epa", "dha"),
            "셀레늄", List.of("셀레늄", "셀렌"),
            "셀렌", List.of("셀레늄", "셀렌"),
            "프로바이오틱스", List.of("프로바이오틱스", "유산균"),
            "유산균", List.of("프로바이오틱스", "유산균"),
            "철분", List.of("철분", "[철]", "철:"));

    private ProductCheck() {
    }

    /** 규칙 표에 없는 고민(AI가 고른 증상)은 고민 이름에서 공백을 뺀 말로 찾고 기능성도 그 말로 확인한다 */
    static Concern concern(String name) {
        Concern known = CONCERNS.get(name.trim());
        if (known != null) {
            return known;
        }
        String word = squeeze(name);
        return new Concern(List.of(word), List.of(word));
    }

    /** 식약처 기능성 문구에 이 고민의 기능성이 있는지 */
    static boolean hasFunction(Concern concern, String function) {
        String f = squeeze(function);
        for (String w : concern.functionWords()) {
            if (f.contains(w)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 기능성 문구에 원료 이름이 모두 적혀 있는지. 원료 이름 없이 기능성만 적힌 묶음이 하나라도 있으면 false.
     * 원료 이름 형태: "[칼슘]", "칼슘 :", "* 칼슘", "1) 칼슘 :", 기능성 말이 없는 짧은 줄("셀레늄").
     * 원료 하나짜리 제품은 대개 이름 없이 기능성만 적혀 있어 false가 된다.
     */
    static boolean namesAllMaterials(String function) {
        if (function == null || function.isBlank()) {
            return false;
        }
        boolean named = false;
        boolean any = false;
        for (String raw : function.split("\\r?\\n")) {
            String line = raw.trim();
            if (line.isEmpty()) {
                named = false; // 빈 줄 다음은 새 원료 묶음
                continue;
            }
            String body = stripMarker(line);
            int colon = body.indexOf(':');
            boolean header = body.startsWith("[")
                    || (colon > 0 && colon <= MAX_NAME && isMaterialName(body.substring(0, colon)))
                    // 이름만 있는 줄 ("셀레늄", "스페인감초추출물(기능성원료인정 제2019-7호)")
                    || (!isFunctionLine(body) && body.length() <= MAX_NAME && !body.startsWith("(")
                            && !NOT_MATERIAL.contains(squeeze(body)));
            if (header) {
                named = true;
            } else if (!named && isFunctionLine(body)) {
                return false;
            }
            any |= isFunctionLine(body);
        }
        return any;
    }

    /**
     * 드시는 것(avoid)이 이 제품의 이름·기능성·기준 규격에 들어 있는지. 같은 원료의 다른 이름도 본다.
     * 예: 드시는 것 "오메가3" ↔ 기능성 "EPA 및 DHA 함유 유지".
     */
    static boolean overlaps(List<String> avoid, String name, String function, String standard) {
        String text = squeeze(name) + "|" + squeeze(function) + "|" + squeeze(standard);
        for (String a : avoid) {
            String key = squeeze(a);
            if (key.length() < 2 && !key.matches("[a-z]")) {
                continue;
            }
            for (String alias : SAME.getOrDefault(key, List.of(key))) {
                if (text.contains(alias)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** 엄격 모드(드시는 것이 있음)에서 보여도 되는 제품인지 */
    static boolean allowed(boolean strict, List<String> avoid, String name, String function, String standard) {
        if (!strict) {
            return true;
        }
        return namesAllMaterials(function) && !overlaps(avoid, name, function, standard);
    }

    /** 검색어 목록 (중복 없이) */
    static List<String> searchWords(List<String> concerns) {
        Set<String> words = new LinkedHashSet<>();
        for (String c : concerns) {
            words.addAll(concern(c).searchWords());
        }
        return new ArrayList<>(words);
    }

    private static boolean isFunctionLine(String body) {
        String b = body.toLowerCase(Locale.ROOT);
        for (String mark : FUNCTION_MARKS) {
            if (b.contains(mark)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isMaterialName(String left) {
        String l = squeeze(left);
        return !l.isEmpty() && !NOT_MATERIAL.contains(l) && !isFunctionLine(left);
    }

    /** 줄 앞의 번호·기호: "-", "*", "•", "1)", "(1)", "①" */
    private static String stripMarker(String line) {
        return line.replaceFirst("^([-*•·]|[0-9]+\\)|\\([0-9]+\\)|[①-⑳])\\s*", "").trim();
    }

    /** 공백·가운뎃점을 빼고 소문자로 */
    static String squeeze(String text) {
        return text == null ? "" : text.replaceAll("[\\s·ㆍ･•]+", "").toLowerCase(Locale.ROOT);
    }
}
