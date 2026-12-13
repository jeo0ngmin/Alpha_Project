package com.medimate.recommend;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.medimate.recommend.model.SupplementProducts;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class ProductLinksTest {

    @Test
    public void termUsesCommonNameInParentheses() {
        assertEquals("오메가3", ProductLinks.searchTerm("EPA 및 DHA 함유 유지(오메가3)"));
        assertEquals("마그네슘 영양제", ProductLinks.searchKeyword(" 마그네슘 "));
        assertEquals(Arrays.asList("오메가3", "루테인"),
                ProductLinks.searchTerms(Arrays.asList("EPA 및 DHA 함유 유지(오메가3)", "오메가3", "", "루테인")));
    }

    @Test
    public void naverSearchUrlIsEncoded() {
        assertEquals("https://m.search.naver.com/search.naver?query=%EB%A3%A8%ED%85%8C%EC%9D%B8+%EC%98%81%EC%96%91%EC%A0%9C",
                ProductLinks.naverSearchUrl("루테인 영양제"));
    }

    /** 제품을 못 받았을 때: 같은 검색어는 버튼 하나, 빈 이름은 건너뛴다 */
    @Test
    public void fallbackIsOneNaverButtonPerTerm() {
        List<ProductLinks.Link> links = ProductLinks.forIngredients(
                Arrays.asList("EPA 및 DHA 함유 유지(오메가3)", "오메가3", "", "루테인"));

        assertEquals(2, links.size());
        assertEquals("네이버에서 '오메가3 영양제' 찾기", links.get(0).label);
        assertEquals("네이버", links.get(0).opens);
        assertTrue(links.get(1).url.startsWith(ProductLinks.NAVER_SEARCH));
    }

    @Test
    public void productTapOpensServerNaverSearch() {
        SupplementProducts.Item item = new SupplementProducts.Item();
        item.rank = 1;
        item.name = " 락토핏 위케어 ";
        item.naverSearchUrl = "https://m.search.naver.com/search.naver?query=x";

        ProductLinks.Link link = ProductLinks.forProduct(item);
        assertEquals("락토핏 위케어", link.label);
        assertEquals("https://m.search.naver.com/search.naver?query=x", link.url);
        assertEquals("네이버 검색", link.opens);

        // 서버 주소가 없거나 https가 아니면 앱이 제품명으로 만든다
        item.naverSearchUrl = "javascript:alert(1)";
        assertEquals(ProductLinks.naverSearchUrl("락토핏 위케어"), ProductLinks.forProduct(item).url);
    }
}
