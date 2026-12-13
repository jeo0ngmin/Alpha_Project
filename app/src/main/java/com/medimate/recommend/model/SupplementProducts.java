package com.medimate.recommend.model;

import java.util.ArrayList;
import java.util.List;

/**
 * POST /supplements/products 응답의 data (설계문서 8-11, backend SupplementProductService.Result).
 * 고민 검색어로 찾아 식약처 인정 기능성을 확인한 제품을 네이버 쇼핑인사이트 클릭 인기 순서로 최대 3개.
 */
public class SupplementProducts {

    public String basis;
    public String from;
    public String to;
    public List<Item> items;

    public List<Item> getItems() {
        return items == null ? new ArrayList<>() : items;
    }

    public static class Item {
        public int rank;
        /** 식약처 신고 제품명 */
        public String name;
        /** 신고 업체 */
        public String company;
        /** 이 제품을 찾은 고민 (예: 위 건강) */
        public String concern;
        /** 네이버 이미지 검색 첫 결과의 미리보기 (https). 없으면 null */
        public String imageUrl;
        /** 제품명 네이버 검색 주소. 제품 말풍선을 누르면 연다 */
        public String naverSearchUrl;
    }
}
