package com.medimate.server.drug;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 약 설명·성분을 짧은 낱말 목록으로 줄인다 (화면과 낭독용). 원문 낱말만 골라 쓰고 새 내용을 지어내지 않는다.
 * 줄이지 못하면 null을 돌려주고, 화면은 원문을 그대로 보여 준다.
 */
public final class BriefText {

    static final String BULLET = "• ";
    /** 이보다 긴 항목은 낱말 끝에서 자른다. 원문 전체는 "전체 보기"로 본다 */
    static final int ITEM_MAX = 40;

    /** e약은요: "이 약은 A, B, C에 사용합니다." */
    private static final Pattern EASY_SENTENCE =
            Pattern.compile("^(?:이 약은\\s*)?(.+?)(?:에|에서)\\s*(?:사용|쓰)(?:합니다|입니다|한다)\\.?$", Pattern.DOTALL);
    /** 허가정보 효능 앞의 함량 줄: "* 5 mg", "10밀리그램 :" */
    private static final Pattern DOSE_HEADER = Pattern.compile(
            "^\\*?\\s*[\\d.,/]+\\s*(?:mg|㎎|g|μg|mcg|ml|mL|밀리그램|밀리그람|그램|마이크로그램)\\s*:?$",
            Pattern.CASE_INSENSITIVE);
    /** 허가정보 항목 제목: "1. 고지혈증 : 설명…" */
    private static final Pattern NUMBERED = Pattern.compile("^\\s*(?:\\d+[.)]|[○●□■◦ㆍ·-])\\s*(.+)$");
    /** 허가정보 성분 줄: "로수바스타틴칼슘 5.2 밀리그램 (로수바스타틴으로서 5mg)" */
    private static final Pattern INGREDIENT_LINE =
            Pattern.compile("^(.+?)\\s+([\\d.,]+)\\s*(\\S+)?(?:\\s*\\((.+)\\))?$");
    private static final Pattern AS_BASE = Pattern.compile("^(.+?)(?:으로서|로서)\\s*([\\d.,]+)\\s*(\\S+)$");

    private BriefText() {
    }

    /** 약 설명(효능). 원문과 같으면 null */
    public static String efficacy(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String t = text.trim();
        List<String> items;
        Matcher easy = EASY_SENTENCE.matcher(t);
        if (!t.contains("\n") && easy.matches() && !easy.group(1).contains(". ")) {
            items = splitTopLevel(easy.group(1));
        } else {
            items = titles(t);
        }
        if (items.isEmpty()) {
            return null;
        }
        String brief = bullets(items);
        return brief.equals(t) ? null : brief;
    }

    /**
     * 허가정보 원료성분 글(MfdsPermitClient.ingredients)을 "• 로수바스타틴 5mg"처럼 줄인다.
     * 총량 줄과 같은 성분이 규격만 달리 두 번 나오는 것은 뺀다. 원문과 같으면 null.
     */
    public static String ingredients(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        Set<String> items = new LinkedHashSet<>();
        for (String line : text.split("\n")) {
            String l = line.trim();
            if (l.isEmpty() || l.startsWith("총량")) {
                continue;
            }
            items.add(ingredient(l));
        }
        if (items.isEmpty()) {
            return null;
        }
        String brief = bullets(new ArrayList<>(items));
        return brief.equals(text.trim()) ? null : brief;
    }

    /** 화면 목록 글을 읽어 줄 문장으로: 글머리표를 빼고 쉼표로 잇는다 */
    public static String spoken(String brief) {
        return brief.replace(BULLET, "").replace("\n", ", ").trim();
    }

    private static String ingredient(String line) {
        Matcher m = INGREDIENT_LINE.matcher(line);
        if (!m.matches()) {
            return line;
        }
        if (m.group(4) != null) {
            Matcher base = AS_BASE.matcher(m.group(4).trim());
            if (base.matches()) { // "로수바스타틴으로서 5mg" → 약효를 내는 성분 이름과 양
                return base.group(1).trim() + " " + number(base.group(2)) + unit(base.group(3));
            }
        }
        String unit = m.group(3) == null ? "" : unit(m.group(3));
        return m.group(1).trim() + " " + number(m.group(2)) + unit;
    }

    private static String number(String n) {
        String s = n.replace(",", "");
        return s.contains(".") ? s.replaceAll("0+$", "").replaceAll("\\.$", "") : s;
    }

    private static String unit(String u) {
        return switch (u) {
            case "밀리그램", "밀리그람", "㎎", "mg" -> "mg";
            case "마이크로그램", "마이크로그람", "㎍", "mcg" -> "μg";
            case "그램", "그람" -> "g";
            case "밀리리터", "㎖" -> "mL";
            default -> u;
        };
    }

    /** 허가정보 효능효과: 번호 붙은 항목 제목만. 제목 뒤의 " : 설명"은 뺀다. 번호 항목이 없으면 쉼표로 나눈 한 줄 */
    private static List<String> titles(String text) {
        List<String> out = new ArrayList<>();
        String[] lines = text.split("\n");
        for (String line : lines) {
            Matcher m = NUMBERED.matcher(line);
            if (m.matches()) {
                String title = m.group(1);
                int colon = title.indexOf(" : ");
                out.add(colon > 0 ? title.substring(0, colon) : title);
            }
        }
        // 허가정보는 "* 5 mg" 같은 함량 줄 다음에 효능을 쓰기도 한다. 함량 줄이 하나면 빼고 본다.
        // 함량 줄이 여럿이면 함량마다 효능이 달라 합치지 않는다 (원문 그대로)
        List<String> body = new ArrayList<>();
        int doseHeaders = 0;
        for (String line : lines) {
            String l = line.trim();
            if (DOSE_HEADER.matcher(l).matches()) {
                doseHeaders++;
            } else if (!l.isEmpty()) {
                body.add(l);
            }
        }
        String one = body.size() == 1 ? body.get(0) : null;
        if (out.isEmpty() && doseHeaders <= 1 && one != null && !one.endsWith("다.") && !one.endsWith("다")) {
            out.addAll(splitTopLevel(one));
            if (out.size() < 2) {
                out.clear();
            }
        }
        return out;
    }

    /** 괄호 밖의 쉼표로 나눈다: "동통(통증), 두통" → [동통(통증), 두통] */
    static List<String> splitTopLevel(String s) {
        List<String> out = new ArrayList<>();
        int depth = 0;
        StringBuilder cur = new StringBuilder();
        for (char c : s.toCharArray()) {
            if (c == '(' || c == '[') {
                depth++;
            } else if ((c == ')' || c == ']') && depth > 0) {
                depth--;
            }
            if (c == ',' && depth == 0) {
                add(out, cur.toString());
                cur.setLength(0);
            } else {
                cur.append(c);
            }
        }
        add(out, cur.toString());
        return out;
    }

    private static void add(List<String> out, String item) {
        String t = item.trim().replaceAll("\\s+", " ");
        if (!t.isEmpty()) {
            out.add(t);
        }
    }

    private static String bullets(List<String> items) {
        List<String> lines = new ArrayList<>();
        for (String item : items) {
            lines.add(BULLET + cut(item.trim()));
        }
        return String.join("\n", lines);
    }

    private static String cut(String item) {
        if (item.length() <= ITEM_MAX) {
            return item;
        }
        int space = item.lastIndexOf(' ', ITEM_MAX);
        int end = space > ITEM_MAX / 2 ? space : ITEM_MAX;
        String head = item.substring(0, end);
        // 괄호 안에서 잘리면 괄호 앞에서 자른다: "고지혈증(type…" → "고지혈증…"
        int open = head.lastIndexOf('(');
        if (open > 0 && open > head.lastIndexOf(')')) {
            head = head.substring(0, open);
        }
        return head.replaceAll("[,(\\s]+$", "") + "…";
    }
}
