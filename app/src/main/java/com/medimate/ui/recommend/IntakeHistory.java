package com.medimate.ui.recommend;

import com.medimate.medication.IntakeRecord;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 영양제 추천 전에 참고할 최근 복용 기록 요약 (설계문서 8-10). 순수 자바라 단위 테스트로 확인한다.
 * 같은 이름의 약은 하나로 묶고, 복용한 날 수가 많은 순서로 둔다.
 */
final class IntakeHistory {

    /** 참고할 기간 (오늘 포함) */
    static final int DAYS = 30;
    /** 질문에서 이름을 읽어 줄 최대 개수. 나머지는 "외 n개"로 줄인다 */
    static final int SPOKEN_MAX = 3;

    enum Answer { YES, NO, UNKNOWN }

    static final class Entry {
        final String name;
        final String dosage;
        final int days;

        Entry(String name, String dosage, int days) {
            this.name = name;
            this.dosage = dosage;
            this.days = days;
        }
    }

    private final List<Entry> entries;

    private IntakeHistory(List<Entry> entries) {
        this.entries = entries;
    }

    /** 기록에 있는 이름 (제품을 거를 때 드시는 것으로 보낸다, 설계문서 8-11) */
    List<String> names() {
        List<String> names = new ArrayList<>();
        for (Entry e : entries) {
            names.add(e.name);
        }
        return names;
    }

    static IntakeHistory empty() {
        return new IntakeHistory(new ArrayList<>());
    }

    static IntakeHistory of(List<IntakeRecord> records) {
        Map<String, Set<String>> dates = new LinkedHashMap<>();
        Map<String, String> dosages = new LinkedHashMap<>();
        for (IntakeRecord record : records) {
            String name = record.drugName.trim();
            if (!record.isTaken() || name.isEmpty()) {
                continue;
            }
            Set<String> days = dates.get(name);
            if (days == null) {
                days = new LinkedHashSet<>();
                dates.put(name, days);
            }
            days.add(record.scheduledDate);
            // 날짜순으로 오므로 마지막 복용량이 남는다
            if (!record.dosage.trim().isEmpty()) {
                dosages.put(name, record.dosage.trim());
            }
        }
        List<Entry> list = new ArrayList<>();
        for (Map.Entry<String, Set<String>> e : dates.entrySet()) {
            String dosage = dosages.get(e.getKey());
            list.add(new Entry(e.getKey(), dosage == null ? "" : dosage, e.getValue().size()));
        }
        // 안정 정렬이라 날 수가 같으면 먼저 나온 순서를 지킨다
        list.sort((a, b) -> Integer.compare(b.days, a.days));
        return new IntakeHistory(list);
    }

    boolean isEmpty() {
        return entries.isEmpty();
    }

    List<Entry> entries() {
        return entries;
    }

    /** 복용 기록을 참고할지 묻는 질문. 낭독용이라 이름은 앞의 몇 개만 읽는다 */
    String question() {
        return "최근 한 달 동안 앱에 기록하신 복용 내역이 있어요(" + spokenNames() + "). "
                + "이 기록을 참고해서, 함께 드시면 주의가 필요하거나 겹치는 성분은 빼고 추천해 드릴까요? "
                + "예 또는 아니요로 말씀해 주세요.";
    }

    String spokenNames() {
        List<String> names = new ArrayList<>();
        for (int i = 0; i < entries.size() && i < SPOKEN_MAX; i++) {
            names.add(entries.get(i).name);
        }
        String joined = String.join(", ", names);
        int rest = entries.size() - names.size();
        return rest > 0 ? joined + " 외 " + rest + "개" : joined;
    }

    /**
     * Claude에게 넘기는 기록. 사용자가 "예"라고 답한 말 뒤에 붙인다.
     * 시스템 프롬프트가 이 머리말을 보고 기록의 약도 medications·links·taking_ingredients에 넣는다.
     */
    String promptNote() {
        StringBuilder sb = new StringBuilder(HEADER);
        for (Entry e : entries) {
            sb.append("\n- ").append(e.name);
            if (!e.dosage.isEmpty()) {
                sb.append(" (").append(e.dosage).append(")");
            }
            sb.append(": ").append(e.days).append("일 복용");
        }
        return sb.toString();
    }

    static final String HEADER = "[앱에 기록된 최근 " + DAYS + "일 복용 내역]";

    /**
     * 예/아니요 답을 읽는다. 부정 표현이 있으면 아니요가 우선이다 ("아니요, 참고하지 마세요").
     * 어느 쪽인지 모르면 UNKNOWN.
     */
    static Answer answer(String text) {
        String t = text.replaceAll("\\s+", "");
        String[] no = {"아니", "싫", "하지마", "말고", "안해", "안돼", "됐어", "필요없"};
        for (String word : no) {
            if (t.contains(word)) {
                return Answer.NO;
            }
        }
        String[] yes = {"예", "네", "넵", "응", "그래", "좋아", "좋습니다", "참고", "해줘", "해주세요", "부탁", "알겠"};
        for (String word : yes) {
            if (t.contains(word)) {
                return Answer.YES;
            }
        }
        return Answer.UNKNOWN;
    }
}
