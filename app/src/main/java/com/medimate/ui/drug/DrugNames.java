package com.medimate.ui.drug;

import java.util.regex.Pattern;

/**
 * 화면에 보여 줄 약 이름. 식약처 품목명은 회사마다 적는 방식이 달라서
 * ("삼성로수바스타틴정5밀리그램(로수바스타틴칼슘)", "케이로틴정5mg(로수바스타틴칼슘)") 같은 모양으로 맞춘다:
 * 괄호 속 성분명·수출명은 빼고, 단위는 mg·g·mL로, 제형과 함량 사이는 한 칸 띄운다 → "삼성로수바스타틴정 5mg".
 * 저장·검색에는 원래 이름을 쓰고, 화면과 낭독에만 쓴다.
 */
public final class DrugNames {

    private static final Pattern PARENS = Pattern.compile("\\s*[(\\[][^()\\[\\]]*[)\\]]");
    private static final Pattern NUMBER_UNIT_GAP = Pattern.compile("(\\d)\\s+(mg|g|μg|mL|IU|%)");
    /** 한글 뒤에 바로 붙은 함량 ("정10/5mg")의 앞을 띄운다 */
    private static final Pattern DOSE_AFTER_HANGUL =
            Pattern.compile("(?<=[가-힣])(?=[\\d.,/]+(mg|g|μg|mL|IU|%))");

    private DrugNames() {
    }

    public static String display(String name) {
        if (name == null) {
            return "";
        }
        String s = name.trim();
        String before;
        do { // 괄호 안에 괄호가 있어도 바깥까지 지운다
            before = s;
            s = PARENS.matcher(s).replaceAll("");
        } while (!s.equals(before));
        s = s.replaceAll("마이크로그(램|람)", "μg")
                .replaceAll("밀리그(램|람)", "mg")
                .replaceAll("밀리리터", "mL")
                .replaceAll("(?<=[\\d.])\\s*그(램|람)", "g")
                .replaceAll("(?i)(?<=[\\d.])\\s*mg", "mg")
                .replaceAll("(?i)(?<=[\\d.])\\s*ml\\b", "mL");
        s = NUMBER_UNIT_GAP.matcher(s).replaceAll("$1$2");
        s = DOSE_AFTER_HANGUL.matcher(s).replaceAll(" ");
        s = s.replaceAll("\\s+", " ").trim();
        // 괄호만 있던 이름처럼 지우고 나서 비면 원래 이름을 쓴다
        return s.isEmpty() ? name.trim() : s;
    }
}
