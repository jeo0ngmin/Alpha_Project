package com.medimate.ui.schedule;

import com.medimate.medication.DoseItem;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 하루의 복용 회차를 약(일정)별로 묶는다. 복약알림 화면의 약 카드 하나가 한 묶음이다. */
public final class MedicationGroups {

    /** 약 하나와 그날의 복용 회차들 (시간순) */
    public static final class Group {
        public final String seriesId;
        public final String drugName;
        public final String dosage;
        public final List<DoseItem> doses = new ArrayList<>();

        Group(String seriesId, String drugName, String dosage) {
            this.seriesId = seriesId;
            this.drugName = drugName;
            this.dosage = dosage;
        }
    }

    private MedicationGroups() {
    }

    /**
     * 같은 일정(seriesId)의 회차를 한 묶음으로 만든다.
     * 묶음 순서는 첫 회차가 빠른 순서, 묶음 안은 받은 순서(시간순)를 그대로 둔다.
     */
    public static List<Group> of(List<DoseItem> doses) {
        Map<String, Group> groups = new LinkedHashMap<>();
        for (DoseItem dose : doses) {
            Group group = groups.get(dose.seriesId);
            if (group == null) {
                group = new Group(dose.seriesId, dose.drugName, dose.dosage);
                groups.put(dose.seriesId, group);
            }
            group.doses.add(dose);
        }
        return new ArrayList<>(groups.values());
    }
}
