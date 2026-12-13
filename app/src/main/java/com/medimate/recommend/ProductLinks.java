package com.medimate.recommend;

import com.medimate.recommend.model.SupplementProducts;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 추천 제품·성분의 링크 버튼 (설계문서 8-9, 8-11).
 * 인기 제품은 말풍선을 누르면 제품명 네이버 검색이 열리고, 제품을 받지 못하면 성분명 네이버 검색 버튼으로 안내한다.
 * 네이버 통합검색은 로그인 없이 열린다 (2026-10-30 확인. 쇼핑 탭 주소는 로그인 화면으로 넘어가서 쓰지 않는다).
 */
public final class ProductLinks {

    static final String NAVER_SEARCH = "https://m.search.naver.com/search.naver?query=";

    /** 버튼 하나: 화면·TalkBack에 보이는 이름, 열 주소, 무엇이 열리는지 (TalkBack이 "…, 네이버 열기"로 읽는다) */
    public static final class Link {
        public final String label;
        public final String url;
        public final String opens;

        public Link(String label, String url, String opens) {
            this.label = label;
            this.url = url;
            this.opens = opens;
        }
    }

    private ProductLinks() {
    }

    public static String naverSearchUrl(String query) {
        try {
            return NAVER_SEARCH + URLEncoder.encode(query, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * 성분명 → 제품 검색어. "EPA 및 DHA 함유 유지(오메가3)"처럼 괄호 안에 흔히 부르는 이름이 있으면 그것을 쓴다.
     */
    public static String searchTerm(String ingredient) {
        String name = ingredient.trim();
        int open = name.indexOf('(');
        int close = name.lastIndexOf(')');
        if (open >= 0 && close > open + 1) {
            name = name.substring(open + 1, close).trim();
        }
        return name;
    }

    /** 성분명 네이버 검색어. 식품이 아닌 영양제가 나오도록 " 영양제"를 붙인다 */
    public static String searchKeyword(String ingredient) {
        return searchTerm(ingredient) + " 영양제";
    }

    /** 성분마다 검색어 하나 (같은 검색어·빈 이름은 뺀다). 서버에 보낼 목록 */
    public static List<String> searchTerms(List<String> ingredients) {
        Set<String> terms = new LinkedHashSet<>();
        for (String ingredient : ingredients) {
            if (!ingredient.trim().isEmpty()) {
                terms.add(searchTerm(ingredient));
            }
        }
        return new ArrayList<>(terms);
    }

    /** 제품을 받지 못했을 때: 성분마다 네이버 검색 버튼 하나 */
    public static List<Link> forIngredients(List<String> ingredients) {
        List<Link> links = new ArrayList<>();
        for (String term : searchTerms(ingredients)) {
            String keyword = term + " 영양제";
            links.add(new Link("네이버에서 '" + keyword + "' 찾기", naverSearchUrl(keyword), "네이버"));
        }
        return links;
    }

    /** 인기 제품 말풍선을 눌렀을 때 열 제품명 네이버 검색 (말풍선에는 버튼을 붙이지 않는다) */
    public static Link forProduct(SupplementProducts.Item item) {
        String name = item.name == null ? "" : item.name.trim();
        String url = item.naverSearchUrl != null && item.naverSearchUrl.startsWith("https://")
                ? item.naverSearchUrl : naverSearchUrl(name);
        return new Link(name, url, "네이버 검색");
    }
}
