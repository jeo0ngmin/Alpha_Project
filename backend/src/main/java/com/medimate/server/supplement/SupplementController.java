package com.medimate.server.supplement;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.medimate.server.common.Api;
import com.medimate.server.common.ApiException;
import com.medimate.server.common.FirebaseAuthFilter;
import com.medimate.server.common.Limits;

import jakarta.servlet.http.HttpServletRequest;

/** 영양제 인기 제품 (앱 설계문서 8-11). 로그인한 사용자만 부른다 (FirebaseAuthFilter). */
@RestController
@RequestMapping("/supplements")
public class SupplementController {

    static final int MAX_CONCERNS = 3;
    static final int MAX_CONCERN_LENGTH = 20;
    static final int MAX_AVOID = 15;
    static final int MAX_AVOID_LENGTH = 40;
    static final int HOURLY = 30;

    /** POST /supplements/products 본문 */
    record ProductsRequest(List<String> concerns, List<String> avoid) {
    }

    private final SupplementProductService products;
    private final Limits limits;

    public SupplementController(SupplementProductService products, Limits limits) {
        this.products = products;
        this.limits = limits;
    }

    /**
     * 고민(예: concern=위 건강)마다 식약처 인정 기능성이 확인된 네이버 쇼핑 클릭 인기 제품, 모두 합쳐 최대 3개.
     * avoid(사용자가 드시는 성분·약·제품 이름)가 있으면 원료 이름이 모두 적혀 있고 겹치지 않는 제품만 준다.
     * 고민과 드시는 약은 건강 정보라 주소에 남지 않게 본문으로 받는다 (요청 본문은 로그에 남기지 않는다).
     */
    @PostMapping("/products")
    Api.Response<SupplementProductService.Result> top(@RequestBody(required = false) ProductsRequest body,
                                                      HttpServletRequest request) {
        List<String> concerns = body == null ? null : body.concerns();
        List<String> avoid = body == null ? null : body.avoid();
        List<String> concernTerms = clean(concerns, "concerns", MAX_CONCERN_LENGTH, "고민");
        if (concernTerms.isEmpty() || concernTerms.size() > MAX_CONCERNS) {
            throw ApiException.badRequest("concerns", "고민을 1~" + MAX_CONCERNS + "개 보내야 합니다.");
        }
        List<String> avoidTerms = clean(avoid, "avoid", MAX_AVOID_LENGTH, "드시는 것");
        if (avoidTerms.size() > MAX_AVOID) {
            throw ApiException.badRequest("avoid", "드시는 것은 " + MAX_AVOID + "개 이하여야 합니다.");
        }
        if (!products.isConfigured()) {
            throw ApiException.of(HttpStatus.SERVICE_UNAVAILABLE, "MM-SUP-5031", "제품 조회 키가 설정되지 않았습니다.",
                    "지금은 제품을 찾아 드릴 수 없어요.");
        }
        limits.rate("supplements:" + FirebaseAuthFilter.clientKey(request), HOURLY, Duration.ofHours(1));
        try {
            return Api.ok(products.topProducts(concernTerms, avoidTerms));
        } catch (NaverHubClient.UnavailableException e) {
            throw ApiException.retryable(HttpStatus.SERVICE_UNAVAILABLE, "MM-SUP-5030", "제품 조회에 실패했습니다.",
                    "지금은 제품을 찾지 못했어요. 잠시 후 다시 시도해 주세요.");
        }
    }

    /** 앞뒤 공백을 떼고 빈 값·중복을 뺀다. 길면 400 */
    private static List<String> clean(List<String> raw, String field, int maxLength, String label) {
        List<String> terms = new ArrayList<>();
        for (String r : raw == null ? List.<String>of() : raw) {
            String t = r == null ? "" : r.trim();
            if (!t.isEmpty() && !terms.contains(t)) {
                if (t.length() > maxLength) {
                    throw ApiException.badRequest(field, label + " 이름은 " + maxLength + "자 이하여야 합니다.");
                }
                terms.add(t);
            }
        }
        return terms;
    }
}
