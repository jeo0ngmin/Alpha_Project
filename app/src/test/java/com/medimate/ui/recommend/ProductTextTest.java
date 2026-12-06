package com.medimate.ui.recommend;

import static org.junit.Assert.assertEquals;

import com.medimate.recommend.model.SupplementProducts;

import org.junit.Test;

import java.util.Arrays;

/** 인기 제품 말풍선·낭독 문장 (설계문서 8-11) */
public class ProductTextTest {

    private static SupplementProducts.Item item(int rank, String name) {
        SupplementProducts.Item item = new SupplementProducts.Item();
        item.rank = rank;
        item.name = name;
        item.company = "업체";
        item.concern = "위 건강";
        return item;
    }

    /** 말풍선에는 순위와 제품명만 (업체·고민은 보이지 않는다) */
    @Test
    public void cardShowsRankAndNameOnly() {
        assertEquals("1위 락토핏 위케어", ProductText.card(item(1, " 락토핏 위케어 ")));
        assertEquals("2위 ", ProductText.card(item(2, null)));
    }

    @Test
    public void spokenReadsNamesOnly() {
        assertEquals("1위 가, 2위 나, 3위 다.",
                ProductText.spoken(Arrays.asList(item(1, "가"), item(2, "나"), item(3, "다"))));
    }

    @Test
    public void limitDropsBlankAndLongNames() {
        assertEquals(Arrays.asList("위 건강", "눈 건강"), RecommendChatViewModel.limit(
                Arrays.asList(" 위 건강 ", "", "가나다라마바사아자차카타파하가나다라마바사", "눈 건강", "피로"), 2, 20));
    }
}
