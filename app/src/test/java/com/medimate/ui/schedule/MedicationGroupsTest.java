package com.medimate.ui.schedule;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.medimate.medication.DoseItem;

import org.junit.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class MedicationGroupsTest {

    private static final LocalDate DAY = LocalDate.of(2026, 11, 10);

    private static DoseItem dose(String series, String name, int hour, DoseItem.Status status) {
        return new DoseItem(series + "_s" + hour + "_20261110", series + "-v1", series, "s" + hour, DAY,
                LocalTime.of(hour, 0), name, "1정", status, null, 0, true);
    }

    @Test
    public void 같은_약의_회차를_한_카드로_묶고_시간순을_지킨다() {
        // 하루 회차는 시간순으로 온다: 혈압약 8시, 소염제 8시, 혈압약 13시, 소염제 13시, 혈압약 18시, 소염제 21시
        List<DoseItem> doses = Arrays.asList(
                dose("bp", "혈압약", 8, DoseItem.Status.TAKEN),
                dose("pain", "소염제", 8, DoseItem.Status.NEEDS_CHECK),
                dose("bp", "혈압약", 13, DoseItem.Status.SCHEDULED),
                dose("pain", "소염제", 13, DoseItem.Status.SCHEDULED),
                dose("bp", "혈압약", 18, DoseItem.Status.SCHEDULED),
                dose("pain", "소염제", 21, DoseItem.Status.SCHEDULED));

        List<MedicationGroups.Group> groups = MedicationGroups.of(doses);

        assertEquals(2, groups.size());
        assertEquals("혈압약", groups.get(0).drugName);
        assertEquals("1정", groups.get(0).dosage);
        assertEquals(3, groups.get(0).doses.size());
        assertEquals(LocalTime.of(8, 0), groups.get(0).doses.get(0).time);
        assertEquals(LocalTime.of(18, 0), groups.get(0).doses.get(2).time);
        assertEquals("소염제", groups.get(1).drugName);
        assertEquals(LocalTime.of(21, 0), groups.get(1).doses.get(2).time);
    }

    @Test
    public void 이름이_같아도_일정이_다르면_다른_카드다() {
        List<MedicationGroups.Group> groups = MedicationGroups.of(Arrays.asList(
                dose("a", "비타민", 8, DoseItem.Status.SCHEDULED),
                dose("b", "비타민", 9, DoseItem.Status.SCHEDULED)));
        assertEquals(2, groups.size());
    }

    @Test
    public void 회차가_없으면_카드도_없다() {
        assertTrue(MedicationGroups.of(Collections.emptyList()).isEmpty());
    }

    @Test
    public void 화면에_보이는_시각은_두_자리_시로_쓴다() {
        assertEquals("오전 08:00", DoseText.clock(LocalTime.of(8, 0)));
        assertEquals("오후 01:00", DoseText.clock(LocalTime.of(13, 0)));
        assertEquals("11월", DoseText.monthOnly(DAY));
        assertEquals("11월 10일 (화)", DoseText.shortDate(DAY));
    }
}
