package com.medimate.server.supplement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

/** 기능성 확인과 드시는 것 거르기 (앱 설계문서 8-11). 문구는 2026-12-06 식약처 상세(MAIN_FNCTN) 실제 응답에서 옮겼다 */
class ProductCheckTest {

    /** 락토핏 위케어: 원료 3개가 모두 이름과 함께 적혀 있다 */
    private static final String LACTOFIT = String.join("\n",
            "프로바이오틱스",
            "(1)유산균 증식 및 유해균 억제에 도움을 줄 수 있음",
            "(2)배변활동 원활에 도움을 줄 수 있음",
            "",
            "셀레늄",
            "(1) 유해산소로부터 세포를 보호하는데 필요",
            "",
            "스페인감초추출물(기능성원료인정 제2019-7호)",
            "(국문) 위 점막 내 헬리코박터균(Helicobacter pylori) 증식을 억제하고 위 점막을 보호하여 위 건강에 도움을 줄 수 있음",
            "(영문) May help to stomach health by protecting gastric mucosa.");

    /** 여에스더 위케어 그린세라: 원료 이름 없이 기능성만 */
    private static final String GREENSERA = "(국문) 위 점막을 보호하여 위 건강에 도움을 줄 수 있음\n"
            + "(영문) May help to maintain healthy stomach by protecting gastric mucosa";

    @Test
    void functionMustMatchConcern() {
        ProductCheck.Concern stomach = ProductCheck.concern("위 건강");
        assertTrue(ProductCheck.hasFunction(stomach, GREENSERA));
        assertTrue(ProductCheck.hasFunction(stomach, LACTOFIT));
        // 제품명에 "위"가 있어도 기능성이 간 건강이면 아니다 ("간건강을 위한 프리미엄 밀크씨슬")
        assertFalse(ProductCheck.hasFunction(stomach, "① 간 건강에 도움을 줄 수 있음"));

        ProductCheck.Concern fatigue = ProductCheck.concern("피로");
        assertTrue(ProductCheck.hasFunction(fatigue, "[홍경천추출물] 스트레스로 인한 피로 개선에 도움을 줄 수 있음"));
        assertFalse(ProductCheck.hasFunction(fatigue, "[헤마토코쿠스추출물] 눈의 피로도 개선에 도움을 줄 수 있음"));

        ProductCheck.Concern immune = ProductCheck.concern("면역");
        assertTrue(ProductCheck.hasFunction(immune, "[아연] 정상적인 면역기능에 필요"));
        assertFalse(ProductCheck.hasFunction(immune, "면역과민반응에 의한 피부상태 개선에 도움을 줄 수 있음"));
    }

    @Test
    void unknownConcernUsesItsOwnWords() {
        ProductCheck.Concern liver = ProductCheck.concern("간 건강");
        assertEquals(List.of("간건강"), liver.searchWords());
        assertTrue(ProductCheck.hasFunction(liver, "[밀크씨슬 추출물] 간 건강에 도움을 줄 수 있음"));
    }

    @Test
    void detectsNamedMaterials() {
        assertTrue(ProductCheck.namesAllMaterials(LACTOFIT));
        assertTrue(ProductCheck.namesAllMaterials("[칼슘]①뼈와 치아 형성에 필요②골다공증발생 위험 감소에 도움을 줌\n"
                + "[마그네슘]①에너지 이용에 필요"));
        assertTrue(ProductCheck.namesAllMaterials("1) EPA 및 DHA 함유 유지 : 혈중 중성지질 개선·혈행 개선에 도움을 줄 수 있음.\n"
                + "2) 마리골드꽃추출물 : 노화로 인해 감소될 수 있는 황반색소밀도를 유지하여 눈 건강에 도움을 줄 수 있음."));
        assertTrue(ProductCheck.namesAllMaterials("- 엠에스엠(MSM, Methyl sulfonylmethane, 디메틸설폰) : 관절 및 연골건강에 도움을 줄 수 있음"));
        assertTrue(ProductCheck.namesAllMaterials("* 마리골드꽃추출물\n① 노화로 인해 감소될 수 있는 황반색소밀도를 유지하여 눈 건강에 도움을 줄 수 있음"));

        assertFalse(ProductCheck.namesAllMaterials(GREENSERA));
        assertFalse(ProductCheck.namesAllMaterials("유산균 증식 및 유해균 억제･배변활동 원활･장 건강에 도움을 줄 수 있음"));
        assertFalse(ProductCheck.namesAllMaterials("(1) 기능성 내용 : 혈중 중성지질 개선･혈행 개선에 도움을 줄 수 있음"));
        // 첫 묶음은 이름이 있지만 빈 줄 다음 묶음에 이름이 없다
        assertFalse(ProductCheck.namesAllMaterials("[칼슘]\n(1) 뼈와 치아 형성에 필요\n\n(1) 에너지 이용에 필요"));
        assertFalse(ProductCheck.namesAllMaterials(""));
    }

    @Test
    void overlapsWithWhatUserTakes() {
        assertTrue(ProductCheck.overlaps(List.of("셀레늄"), "락토핏 위케어", LACTOFIT, ""));
        assertTrue(ProductCheck.overlaps(List.of("오메가3"), "x", "EPA 및 DHA 함유 유지 : 혈행 개선", ""));
        assertTrue(ProductCheck.overlaps(List.of("유산균"), "x", LACTOFIT, ""));
        assertFalse(ProductCheck.overlaps(List.of("마그네슘", "타이레놀정500밀리그램"), "락토핏 위케어", LACTOFIT, ""));
    }

    @Test
    void strictModeNeedsNamedMaterialsWithoutOverlap() {
        assertTrue(ProductCheck.allowed(false, List.of(), "그린세라", GREENSERA, ""));
        assertFalse(ProductCheck.allowed(true, List.of("마그네슘"), "그린세라", GREENSERA, ""));
        assertTrue(ProductCheck.allowed(true, List.of("마그네슘"), "락토핏 위케어", LACTOFIT, ""));
        assertFalse(ProductCheck.allowed(true, List.of("셀레늄"), "락토핏 위케어", LACTOFIT, ""));
    }
}
