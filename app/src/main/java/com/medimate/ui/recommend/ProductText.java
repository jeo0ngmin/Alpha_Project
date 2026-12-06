package com.medimate.ui.recommend;

import com.medimate.recommend.model.SupplementProducts;

import java.util.ArrayList;
import java.util.List;

/** 인기 제품 말풍선과 낭독 문장 (설계문서 8-11). 순수 자바라 단위 테스트로 확인한다 */
final class ProductText {

    static final String FALLBACK = "지금은 인기 제품을 찾지 못했어요. 추천한 성분을 네이버에서 찾아볼 수 있게 아래에 버튼을 붙였어요. "
            + "제품을 고르기 전에 성분과 함량, 주의사항을 꼭 확인하세요.";
    /** 제품 말풍선을 누르면 열리는 것. TalkBack이 제품명 뒤에 읽는다 */
    static final String TAP_HINT = "누르면 네이버 검색이 열려요";

    private ProductText() {
    }

    /** 제품 말풍선: 순위와 제품명만 ("1위 락토핏 위케어"). 사진은 말풍선 아래에 붙는다 */
    static String card(SupplementProducts.Item item) {
        return item.rank + "위 " + (item.name == null ? "" : item.name.trim());
    }

    /** 낭독: "1위 …, 2위 …, 3위 …." (안내 문장 없이 바로 제품, 2026-12-07 사용자 요청) */
    static String spoken(List<SupplementProducts.Item> items) {
        List<String> names = new ArrayList<>();
        for (SupplementProducts.Item item : items) {
            names.add(card(item));
        }
        return String.join(", ", names) + ".";
    }
}
