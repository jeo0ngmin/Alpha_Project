package com.medimate.ui.recommend;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.medimate.medication.IntakeRecord;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** 영양제 추천에서 참고할 최근 복용 기록 요약 (설계문서 8-10) */
public class IntakeHistoryTest {

    private static IntakeRecord record(String name, String dosage, String date, String status) {
        IntakeRecord r = new IntakeRecord();
        r.drugName = name;
        r.dosage = dosage;
        r.scheduledDate = date;
        r.status = status;
        return r;
    }

    private static IntakeRecord taken(String name, String date) {
        return record(name, "1정", date, IntakeRecord.STATUS_TAKEN);
    }

    @Test
    public void groupsByNameAndSortsByDays() {
        IntakeHistory h = IntakeHistory.of(Arrays.asList(
                taken("오메가3", "2026-11-10"),
                taken("씬지로이드", "2026-11-10"),
                taken("씬지로이드", "2026-11-11"),
                // 같은 날 두 회차는 하루로 센다
                taken("씬지로이드", "2026-11-11")));

        assertEquals(2, h.entries().size());
        assertEquals("씬지로이드", h.entries().get(0).name);
        assertEquals(2, h.entries().get(0).days);
        assertTrue(h.promptNote().startsWith(IntakeHistory.HEADER));
        assertTrue(h.promptNote().contains("- 씬지로이드 (1정): 2일 복용"));
    }

    @Test
    public void cancelledAndBlankAreIgnored() {
        IntakeHistory h = IntakeHistory.of(Arrays.asList(
                record("루테인", "1캡슐", "2026-11-10", IntakeRecord.STATUS_CANCELLED),
                taken("  ", "2026-11-10")));

        assertTrue(h.isEmpty());
        assertTrue(IntakeHistory.of(new ArrayList<>()).isEmpty());
    }

    @Test
    public void questionReadsOnlyFirstNames() {
        List<IntakeRecord> records = new ArrayList<>();
        for (String name : new String[]{"가", "나", "다", "라", "마"}) {
            records.add(taken(name, "2026-11-10"));
        }

        String q = IntakeHistory.of(records).question();
        assertTrue(q.contains("(가, 나, 다 외 2개)"));
        assertTrue(q.contains("예 또는 아니요"));
    }

    @Test
    public void readsYesAndNo() {
        assertEquals(IntakeHistory.Answer.YES, IntakeHistory.answer("네"));
        assertEquals(IntakeHistory.Answer.YES, IntakeHistory.answer("예 참고해 주세요"));
        assertEquals(IntakeHistory.Answer.YES, IntakeHistory.answer("응 그래"));
        assertEquals(IntakeHistory.Answer.NO, IntakeHistory.answer("아니요"));
        // 부정이 섞이면 아니요가 우선이다
        assertEquals(IntakeHistory.Answer.NO, IntakeHistory.answer("아니요, 참고하지 마세요"));
        assertEquals(IntakeHistory.Answer.NO, IntakeHistory.answer("참고 안 해도 돼요"));
        assertEquals(IntakeHistory.Answer.UNKNOWN, IntakeHistory.answer("음"));
        assertFalse(IntakeHistory.answer("글쎄요") == IntakeHistory.Answer.YES);
    }
}
