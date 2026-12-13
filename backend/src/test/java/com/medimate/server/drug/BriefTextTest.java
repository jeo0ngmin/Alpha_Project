package com.medimate.server.drug;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import com.medimate.server.pill.MfdsPermitClient;

/** 실제 e약은요·허가정보 응답(2026-12-06)에서 가져온 글로 확인한다 */
class BriefTextTest {

    @Test
    void e약은요_효능을_낱말_목록으로() {
        String brief = BriefText.efficacy("이 약은 감기로 인한 발열 및 동통(통증), 두통, 신경통, 근육통, 월경통, "
                + "염좌통(삔 통증), 치통, 관절통, 류마티양 동통(통증)에 사용합니다.");
        assertThat(brief).startsWith("• 감기로 인한 발열 및 동통(통증)\n• 두통\n• 신경통\n")
                .endsWith("• 류마티양 동통(통증)");
        // 괄호 안 쉼표는 나누지 않는다
        assertThat(BriefText.efficacy("이 약은 감기의 여러 증상(콧물, 코막힘, 재채기)의 완화에 사용합니다."))
                .isEqualTo("• 감기의 여러 증상(콧물, 코막힘, 재채기)의 완화");
    }

    @Test
    void 허가정보_효능은_항목_제목만() {
        String text = "1. 다음의 심장혈관 질환에 대한 위험성감소\n관상동맥 심질환 환자에서…\n2. 고지혈증\n원발성 고콜레스테롤혈증…\n"
                + "3. 원발성 고콜레스테롤혈증(type IIa), 복합형 고지혈증(type IIb) : 식이 및 운동으로 조절이 안 될 경우 식이요법의 보조제";
        assertThat(BriefText.efficacy(text)).isEqualTo("• 다음의 심장혈관 질환에 대한 위험성감소\n• 고지혈증\n"
                + "• 원발성 고콜레스테롤혈증(type IIa), 복합형 고지혈증…");
        // 번호 없이 쉼표로 나열된 한 문단
        assertThat(BriefText.efficacy("류마티스관절염, 골관절염, 강직성척추염"))
                .isEqualTo("• 류마티스관절염\n• 골관절염\n• 강직성척추염");
        // 함량 줄 하나 + 쉼표 나열 (토렘정5밀리그람, 2026-12-06 에뮬레이터에서 확인)
        assertThat(BriefText.efficacy("* 5 mg\n경증 내지 중등도 본태고혈압, 부종(울혈심부전, 간경변, 신질환)"))
                .isEqualTo("• 경증 내지 중등도 본태고혈압\n• 부종(울혈심부전, 간경변, 신질환)");
        // 함량마다 효능이 다르면 합치지 않는다
        assertThat(BriefText.efficacy("* 5 mg\n본태고혈압, 부종\n* 10 mg\n부종, 신질환")).isNull();
        // 줄일 수 없는 글은 그대로 (null)
        assertThat(BriefText.efficacy("원발성 고콜레스테롤혈증\n이 약은 식이요법의 보조제로 사용한다.")).isNull();
        assertThat(BriefText.efficacy(null)).isNull();
    }

    @Test
    void 성분은_약효_성분과_양만_한_번씩() {
        String stored = MfdsPermitClient.ingredients("총량 : 1 정 (약 222.45 mg) 중|성분명 : 로수바스타틴칼슘|분량 : 5.2|단위 : 밀리그램|규격 : EP|성분정보 : 로수바스타틴으로서 5mg;"
                + "총량 : 1 정 (약 222.45 mg) 중|성분명 : 에제티미브|분량 : 10.0|단위 : 밀리그램|규격 : USP|성분정보 : ;"
                + "총량 : 1 정 (약 222.45 mg) 중|성분명 : 로수바스타틴칼슘|분량 : 5.2|단위 : 밀리그램|규격 : 별첨규격(전과동)|성분정보 : 로수바스타틴으로서 5mg;"
                + "총량 : 1 정 (약 222.45 mg) 중|성분명 : 에제티미브|분량 : 10.0|단위 : 밀리그램|규격 : 별첨규격(전과동)|성분정보 :");
        assertThat(BriefText.ingredients(stored)).isEqualTo("• 로수바스타틴 5mg\n• 에제티미브 10mg");
        assertThat(BriefText.ingredients(MfdsPermitClient.ingredients(
                "총량 : 1 정 (206.0 mg) 중|성분명 : 아세클로페낙|분량 : 100.0|단위 : 밀리그램|규격 : KP|성분정보 :")))
                .isEqualTo("• 아세클로페낙 100mg");
    }

    @Test
    void 상세_항목은_짧은_글과_원문을_함께_준다() {
        DrugInfoService.Info info = new DrugInfoService.Info("이 약은 두통, 치통에 사용합니다.", null, null, null, null, null, null);
        DrugInfoService.Section s = DrugInfoService.sections(new DrugInfoService.Lookup("FOUND", info, null)).stream()
                .filter(x -> x.key().equals("DESCRIPTION")).findFirst().orElseThrow();
        assertThat(s.text()).isEqualTo("• 두통\n• 치통");
        assertThat(s.fullText()).isEqualTo("이 약은 두통, 치통에 사용합니다.");
        assertThat(s.ttsText()).isEqualTo("약 설명입니다. 두통, 치통").doesNotContain("•");
    }
}
