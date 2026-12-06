package com.medimate.recommend.model;

import java.util.List;

/** POST /supplements/products 본문 (설계문서 8-11, backend SupplementController.ProductsRequest) */
public class SupplementProductsRequest {

    /** 고민 1~3개 (예: 위 건강), 각 20자 이하 */
    public final List<String> concerns;
    /** 드시는 성분·약·제품 이름 15개 이하, 각 40자 이하 */
    public final List<String> avoid;

    public SupplementProductsRequest(List<String> concerns, List<String> avoid) {
        this.concerns = concerns;
        this.avoid = avoid;
    }
}
