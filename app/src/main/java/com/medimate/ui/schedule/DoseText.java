package com.medimate.ui.schedule;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** 복약 화면·알림에 쓰는 날짜·시각 표기. */
public final class DoseText {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("a h:mm", Locale.KOREAN);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("M월 d일 EEEE", Locale.KOREAN);
    private static final DateTimeFormatter FULL_DATE = DateTimeFormatter.ofPattern("yyyy년 M월 d일", Locale.KOREAN);
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("yyyy년 M월", Locale.KOREAN);
    private static final DateTimeFormatter WEEKDAY = DateTimeFormatter.ofPattern("E", Locale.KOREAN);

    private DoseText() {
    }

    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("a hh:mm", Locale.KOREAN);
    private static final DateTimeFormatter MONTH_ONLY = DateTimeFormatter.ofPattern("M월", Locale.KOREAN);
    private static final DateTimeFormatter SHORT_DATE = DateTimeFormatter.ofPattern("M월 d일 (E)", Locale.KOREAN);

    /** 버튼·목록에 보이는 시각. JE 디자인처럼 "오전 08:00". 읽어 줄 때는 time()을 쓴다 */
    public static String clock(LocalTime time) {
        return time.format(CLOCK);
    }

    /** 달력 카드의 "11월" */
    public static String monthOnly(LocalDate date) {
        return date.format(MONTH_ONLY);
    }

    /** "11월 10일 (화)" */
    public static String shortDate(LocalDate date) {
        return date.format(SHORT_DATE);
    }

    /** 복용법 참고 줄에 쓸 짧은 글의 최대 길이 */
    static final int BRIEF_DOSAGE_MAX = 60;

    /**
     * 허가정보 용법·용량처럼 수십 줄인 원문을 참고 줄에 넣을 만큼 짧게 줄인다.
     * 내용을 바꾸지 않고 앞부분만 쓰며, 잘랐으면 끝에 "…"을 붙인다.
     */
    public static String briefDosage(String dosage) {
        if (dosage == null) {
            return "";
        }
        String text = dosage.trim().replaceAll("\\s+", " ");
        if (text.length() <= BRIEF_DOSAGE_MAX) {
            return text;
        }
        String head = text.substring(0, BRIEF_DOSAGE_MAX);
        // 되도록 문장이나 낱말 끝에서 자른다
        int cut = Math.max(head.lastIndexOf(". "), head.lastIndexOf(", "));
        if (cut < BRIEF_DOSAGE_MAX / 2) {
            cut = head.lastIndexOf(' ') - 1;
        }
        if (cut < BRIEF_DOSAGE_MAX / 2) {
            cut = BRIEF_DOSAGE_MAX - 1;
        }
        return head.substring(0, cut + 1).trim().replaceAll("[.,]$", "") + "…";
    }

    public static String time(LocalTime time) {
        return time.format(TIME);
    }

    public static String date(LocalDate date) {
        return date.format(DATE);
    }

    public static String fullDate(LocalDate date) {
        return date.format(FULL_DATE);
    }

    public static String month(YearMonth month) {
        return month.format(MONTH);
    }

    public static String weekday(LocalDate date) {
        return date.format(WEEKDAY);
    }
}
