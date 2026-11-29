package com.medimate.ui.schedule;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class DoseTextTest {

    @Test
    public void 짧은_복용법은_그대로_쓴다() {
        assertEquals("1회 1정 1일 3회 3일분", DoseText.briefDosage(" 1회 1정 1일 3회 3일분 "));
        assertEquals("", DoseText.briefDosage(null));
    }

    @Test
    public void 줄바꿈과_여러_공백은_한_칸으로_줄인다() {
        assertEquals("성인 1일 1회 1정", DoseText.briefDosage("성인\n1일 1회\n\n  1정"));
    }

    @Test
    public void 허가정보처럼_긴_복용법은_앞부분만_쓰고_말줄임표를_붙인다() {
        String full = "이 약은 1일 1회 식사와 관계없이 물과 함께 경구투여한다. 가급적 매일 같은 시간(예 : 아침)에 투여하는 것이 권장된다.\n"
                + "초회용량 및 유지용량은 환자의 상태에 따라 조절하며 최대 용량을 넘지 않는다.";
        String brief = DoseText.briefDosage(full);
        assertTrue(brief.length() <= DoseText.BRIEF_DOSAGE_MAX + 1);
        assertTrue(brief.endsWith("…"));
        // 내용을 바꾸지 않고 원문 앞부분만 쓴다
        assertTrue(full.replaceAll("\\s+", " ").startsWith(brief.substring(0, brief.length() - 1)));
        assertEquals("이 약은 1일 1회 식사와 관계없이 물과 함께 경구투여한다…", brief);
    }
}
