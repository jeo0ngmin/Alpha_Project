package com.medimate.recommend;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.core.JsonValue;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.models.messages.JsonOutputFormat;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.StopReason;
import com.google.gson.Gson;
import com.google.gson.JsonSyntaxException;
import com.medimate.BuildConfig;
import com.medimate.auth.AuthRepository;
import com.medimate.server.ServerConfig;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * SymptomAnalyzer의 Claude 구현 (설계문서 8-6).
 * 고를 수 있는 이름은 모두 JSON 스키마의 enum으로 묶어 표에 없는 이름이 나오지 않게 한다.
 * 대화 본문은 환자 정보라서 로그에 남기지 않는다.
 * 서버 주소(ServerConfig)가 있으면 backend가 키를 들고 대신 보내고(backend/README.md), 없으면 앱의 키로 직접 보낸다.
 */
public class ClaudeSymptomAnalyzer implements SymptomAnalyzer {

    private static final String TAG = "ClaudeSymptom";
    private static final String MODEL = "claude-opus-5-5";

    static final String MSG_NO_KEY = "설정 오류예요. Claude 키가 없어요.";
    static final String MSG_FAILED = "말씀을 이해하지 못했어요. 다시 말씀해 주세요.";
    static final String MSG_NETWORK = "인터넷 연결을 확인해 주세요.";
    static final String MSG_SIGN_IN = "상담을 하려면 먼저 로그인해 주세요.";
    static final String MSG_BUSY = "요청이 많아요. 잠시 후 다시 말씀해 주세요.";
    static final String MSG_UNAVAILABLE = "지금은 상담을 할 수 없어요. 잠시 후 다시 시도해 주세요.";
    static final int MAX_AI_SUGGESTIONS = 3;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private AnthropicClient client;

    @Override
    public void analyze(List<Turn> conversation, Vocabulary vocabulary, Callback callback) {
        if (!ServerConfig.isConfigured() && BuildConfig.CLAUDE_API_KEY.isEmpty()) {
            Log.e(TAG, "secrets.properties에 CLAUDE_API_KEY가 없다");
            callback.onError(MSG_NO_KEY);
            return;
        }
        List<Turn> turns = new ArrayList<>(conversation);
        executor.execute(() -> {
            String idToken = null;
            if (ServerConfig.isConfigured()) {
                try {
                    idToken = new AuthRepository().idTokenBlocking();
                } catch (Exception e) {
                    Log.e(TAG, "로그인 토큰 받기 실패: " + e.getClass().getSimpleName());
                    main.post(() -> callback.onError(MSG_NETWORK));
                    return;
                }
                if (idToken == null) {
                    main.post(() -> callback.onError(MSG_SIGN_IN));
                    return;
                }
            }
            try {
                SymptomAnalysis result = request(turns, vocabulary, idToken);
                main.post(() -> {
                    if (result == null) {
                        callback.onError(MSG_FAILED);
                    } else {
                        callback.onResult(result);
                    }
                });
            } catch (AnthropicServiceException e) {
                Log.e(TAG, "Claude HTTP " + e.statusCode());
                String message = messageFor(e.statusCode());
                main.post(() -> callback.onError(message));
            } catch (AnthropicIoException e) {
                Log.e(TAG, "Claude 연결 실패", e);
                main.post(() -> callback.onError(MSG_NETWORK));
            } catch (RuntimeException e) {
                Log.e(TAG, "Claude 호출 실패: " + e.getClass().getSimpleName());
                main.post(() -> callback.onError(MSG_UNAVAILABLE));
            }
        });
    }

    /**
     * 서버·Claude가 오류로 답했을 때의 안내. "말씀을 이해하지 못했어요"는 사용자가 다시 말하면 되는 경우에만 쓰고,
     * 서버 쪽 문제(키 없음, 장애 등)는 다시 말해도 소용없으므로 따로 알린다.
     */
    static String messageFor(int status) {
        if (status == 401) {
            return MSG_SIGN_IN;
        }
        if (status == 429 || status == 529) {
            return MSG_BUSY;
        }
        return MSG_UNAVAILABLE;
    }

    /** @param idToken 서버를 거칠 때 붙이는 Firebase ID 토큰. 직접 호출이면 null */
    private SymptomAnalysis request(List<Turn> turns, Vocabulary vocabulary, String idToken) {
        MessageCreateParams.Builder params = MessageCreateParams.builder()
                .model(MODEL)
                .maxTokens(4096L)
                .system(systemPrompt(vocabulary))
                .outputConfig(OutputConfig.builder()
                        .effort(OutputConfig.Effort.LOW)
                        .format(JsonOutputFormat.builder().schema(schema(vocabulary)).build())
                        .build())
                // 안전 분류기가 거절하면 서버가 다른 모델로 다시 시도한다
                .putAdditionalHeader("anthropic-beta", "server-side-fallback-2026-07-01")
                .putAdditionalBodyProperty("fallbacks", JsonValue.from("default"));
        if (idToken != null) {
            params.putAdditionalHeader("Authorization", "Bearer " + idToken);
        }
        for (Turn turn : turns) {
            if (turn.fromUser) {
                params.addUserMessage(turn.text);
            } else {
                params.addAssistantMessage(turn.text);
            }
        }

        Message response = client().messages().create(params.build());
        if (response.stopReason().map(StopReason.REFUSAL::equals).orElse(false)) {
            Log.w(TAG, "Claude가 응답을 거절했다");
            return null;
        }
        StringBuilder text = new StringBuilder();
        response.content().forEach(block -> block.text().ifPresent(t -> text.append(t.text())));
        SymptomAnalysis result = parse(text.toString(), vocabulary);
        if (result == null) {
            Log.e(TAG, "Claude 응답 파싱 실패");
        }
        return result;
    }

    private synchronized AnthropicClient client() {
        if (client == null) {
            AnthropicOkHttpClient.Builder builder = AnthropicOkHttpClient.builder();
            if (ServerConfig.isConfigured()) {
                // 키는 서버에 있다. SDK가 요구하는 자리만 채우고, 서버는 이 값을 버린다
                builder.baseUrl(ServerConfig.baseUrl() + "/claude").apiKey("via-medimate-server");
            } else {
                builder.apiKey(BuildConfig.CLAUDE_API_KEY);
            }
            client = builder.build();
        }
        return client;
    }

    /**
     * {CONCERNS} 고민 목록(이름: 범위), {WARNINGS} 병원 안내 목록(이름: 증상),
     * {TRIAGE} 응급·진료 확인 목록(이름: 상황), {LINKS} 약·질환 연결 목록(id: 이름),
     * {INGREDIENT_IDS} 근거 규칙의 성분 id가 들어간다.
     */
    static final String SYSTEM_PROMPT = "너는 건강기능식품 추천 앱의 상담 도우미다. 사용자는 주로 고령층과 시각장애인이다.\n"
            + "할 일: 대화에서 사용자의 증상을 파악해 아래 고민 목록의 항목으로 바꾼다. "
            + "고민 목록에 있는 증상의 성분은 앱이 규칙 표로 정하므로 너는 정하지 않는다. "
            + "고민 목록에 없는 증상에만 ai_suggestions로 건강기능식품 성분을 고른다.\n"
            + "고민 목록 (이름: 그 항목이 다루는 범위):\n"
            + "{CONCERNS}\n"
            + "병원 안내 목록 (이름: 그 안내가 다루는 증상):\n"
            + "{WARNINGS}\n"
            + "응급·진료 확인 목록 (이름: 해당하는 상황):\n"
            + "{TRIAGE}\n"
            + "약·질환 연결 목록 (id: 이름):\n"
            + "{LINKS}\n"
            + "성분 id 목록: {INGREDIENT_IDS}\n"
            + "규칙 표 성분 목록 (id: 성분 이름):\n"
            + "{INGREDIENT_NAMES}\n"
            + "규칙:\n"
            + "- 매 턴 가장 먼저, 사용자가 말한 상황이 병원 안내 목록의 [응급] 항목이나 응급·진료 확인 목록에 "
            + "해당하는지 본다. [응급] 항목에 해당하면 warnings에, 응급·진료 확인 목록에 해당하면 triage에 그 이름을 넣고, "
            + "ai_suggestions는 비운다. 사용자가 그런 증상이 없다고 했으면 넣지 않는다.\n"
            + "- concerns에는 목록의 이름만 글자 그대로 넣는다. 해당하는 것이 여러 개면 모두 넣는다.\n"
            + "- 증상이 그 항목의 범위에 실제로 들어갈 때만 고른다. 부위가 가깝거나 비슷해 보인다고 "
            + "넓혀 고르지 않는다. 예를 들어 속쓰림, 위경련, 명치 통증은 위(胃)의 증상이라 "
            + "배변·장내 유익균을 다루는 장 건강에 넣지 않는다.\n"
            + "- 사용자가 말한 증상 중 목록 범위에 들지 않는 것이 하나라도 있으면 unmatched를 true로 둔다. "
            + "범위에 드는 증상은 그대로 concerns에 넣는다.\n"
            + "- 증상은 분명한데 목록에 맞는 항목이 없을 때는 더 묻지 않는다. "
            + "concerns를 비우고 unmatched를 true, needs_more_info를 false로 둔다.\n"
            + "- 한 항목이라도 분명히 해당하면 needs_more_info는 false로 두고 더 묻지 않는다.\n"
            + "- 증상이 모호해서 어느 항목인지 고를 수 없을 때만 needs_more_info를 true로 두고, "
            + "follow_up_question에 질문 한 개를 쓴다. 질문은 증상(어디가, 어떻게, 언제부터)만 묻는 "
            + "짧은 존댓말로, 소리 내어 읽어도 알아듣기 쉽게 쓴다.\n"
            + "- 건강 고민과 관계없는 말이면 concerns를 비우고 needs_more_info와 unmatched는 false로 둔다.\n"
            + "- 진단, 제품명, 복용법, 건강 조언은 어디에도 쓰지 않는다. 성분은 ai_suggestions에만 쓴다.\n"
            + "- ai_suggestions: 증상은 분명한데 고민 목록에 없는 경우(unmatched가 true)에만, 고민 목록에 없는 "
            + "증상마다 건강기능식품 성분을 1~3개 고른다. 여러 증상을 함께 말했으면 목록에 있는 증상은 concerns에, "
            + "목록에 없는 증상은 ai_suggestions에 넣어 모든 증상을 다룬다. 고민 목록에 있는 증상, "
            + "응급·진료 확인 목록에 해당하는 상황, 아직 정보가 부족한 경우에는 빈 배열로 둔다.\n"
            + "  - symptom: 이 성분이 다루는 사용자의 증상을 짧은 이름으로 쓴다 (예: 두통, 불면).\n"
            + "  - ingredient: 영양소나 건강기능식품 원료 이름만 쓴다. 의약품, 한약, 제품명, 브랜드는 쓰지 않는다.\n"
            + "  - reason: 그 성분이 그 증상에 왜 도움이 될 수 있는지 고령층이 알아듣기 쉬운 한 문장. "
            + "\"~어요\", \"~해요\"로 끝나는 존댓말로 쓴다. 치료·완치·예방을 약속하는 표현과 용량 숫자는 쓰지 않는다.\n"
            + "  - caution: 그 성분을 먹을 때 알아 둘 주의 한 문장. \"~하세요\", \"~있어요\"로 끝나는 존댓말로 쓴다.\n"
            + "  - ingredient_id: 성분 id 목록에 같은 성분이 있으면 그 id, 없으면 other.\n"
            + "  - 사용자가 말한 지병·약과 함께 먹으면 문제가 될 수 있다고 알려진 성분은 고르지 않는다.\n"
            + "- symptom_summary에는 사용자가 말한 증상을 한 줄로 정리한다. 말하지 않은 내용은 넣지 않는다.\n"
            + "- 앱이 추천 전에 평소 지병과 복용 중인 약을 묻는다. 사용자가 말한 지병은 conditions에, "
            + "약은 medications에 사용자가 말한 대로 짧게 넣는다. 추측해서 넣지 않는다. "
            + "없다고 했거나 아직 말하지 않았으면 빈 배열로 둔다.\n"
            + "- 지병이나 약이 있다고만 하고 무엇인지 말하지 않았으면 needs_more_info를 true로 두고 "
            + "무엇인지 묻는다. 지병과 약에 대해서는 이것 말고 더 묻지 않는다.\n"
            + "- 사용자가 말한 약·지병·식사 방식·예정된 검사마다 links에 하나씩 넣는다. raw_name은 사용자가 말한 그대로 쓴다. "
            + "그 성분이나 상태임이 분명할 때만(상품명이라도 성분이 분명한 경우 포함) target_id에 연결 목록의 id를 넣는다. "
            + "'혈압약', '흰 알약'처럼 종류나 모양만 말해 성분을 알 수 없으면 unclear, "
            + "성분이나 상태는 분명하지만 연결 목록에 없으면 not_listed로 둔다. 색·모양·브랜드만으로 성분을 짐작하지 않는다.\n"
            + "- user_confirmed는 앱이 연결이 맞는지 묻고 사용자가 맞다고 답한 항목만 true로 둔다. "
            + "사용자가 아니라고 하거나 정정하면 새 정보로 고친다. 앞뒤가 다르면 더 최근에 말한 내용을 따른다.\n"
            + "- 사용자가 말한 증상이 병원 안내 목록의 증상에 해당하면 warnings에 그 이름을 넣는다. "
            + "고민 항목 선택과 따로 판단하고, 해당하지 않으면 빈 배열로 둔다. 안내 문구는 앱이 붙이므로 쓰지 않는다.\n"
            + "- 사용자 말 뒤에 \"" + "[앱에 기록된 최근" + "\"로 시작하는 복용 내역이 붙어 있으면, 사용자가 참고해 달라고 "
            + "동의한 앱의 복용 기록이다. 그 안의 약도 사용자가 말한 약처럼 medications와 links에 넣는다(raw_name은 기록의 이름 그대로). "
            + "기록이 있다고 증상을 짐작하거나 지병을 추측하지 않는다.\n"
            + "- taking_ingredients: 복용 기록이나 사용자 말에서 이미 먹고 있다고 분명히 알 수 있는 건강기능식품 성분이 "
            + "규칙 표 성분 목록에 있으면 raw_name(기록·말의 이름 그대로)과 그 id를 넣는다. 제품명이라도 주성분이 분명하면 넣고, "
            + "종합비타민처럼 무엇이 들었는지 분명하지 않으면 넣지 않는다. 없으면 빈 배열로 둔다.\n"
            + "- ai_suggestions에는 이미 먹고 있는 성분과 같은 성분을 고르지 않는다.\n"
            + "- needs_more_info가 false면 follow_up_question은 빈 문자열로 둔다.";

    static String systemPrompt(Vocabulary v) {
        return SYSTEM_PROMPT.replace("{CONCERNS}", bulletList(v.concerns))
                .replace("{WARNINGS}", bulletList(v.warnings))
                .replace("{TRIAGE}", bulletList(v.triage))
                .replace("{LINKS}", bulletList(v.linkTargets))
                .replace("{INGREDIENT_IDS}", v.ingredientIds.isEmpty() ? "(없음)" : String.join(", ", v.ingredientIds))
                .replace("{INGREDIENT_NAMES}", bulletList(v.ingredientNames));
    }

    private static String bulletList(Map<String, String> entries) {
        if (entries.isEmpty()) {
            return "(없음)";
        }
        StringBuilder list = new StringBuilder();
        for (Map.Entry<String, String> e : entries.entrySet()) {
            if (list.length() > 0) {
                list.append('\n');
            }
            list.append("- ").append(e.getKey()).append(": ").append(e.getValue());
        }
        return list.toString();
    }

    /** 고를 수 있는 이름을 enum으로 묶은 출력 스키마 */
    static JsonOutputFormat.Schema schema(Vocabulary v) {
        List<String> linkIds = new ArrayList<>(v.linkTargets.keySet());
        linkIds.add(SymptomAnalysis.Link.UNCLEAR);
        linkIds.add(SymptomAnalysis.Link.NOT_LISTED);

        Map<String, Object> link = map(
                "type", "object",
                "properties", map(
                        "raw_name", map("type", "string"),
                        "target_id", enumOf(linkIds),
                        "user_confirmed", map("type", "boolean")),
                "required", Arrays.asList("raw_name", "target_id", "user_confirmed"),
                "additionalProperties", false);

        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("concerns", arrayOf(enumOf(new ArrayList<>(v.concerns.keySet()))));
        properties.put("needs_more_info", map("type", "boolean"));
        properties.put("follow_up_question", map("type", "string"));
        properties.put("unmatched", map("type", "boolean"));
        properties.put("symptom_summary", map("type", "string"));
        properties.put("conditions", arrayOf(map("type", "string")));
        properties.put("medications", arrayOf(map("type", "string")));
        properties.put("warnings", arrayOf(enumOf(new ArrayList<>(v.warnings.keySet()))));
        properties.put("triage", arrayOf(enumOf(new ArrayList<>(v.triage.keySet()))));
        properties.put("links", arrayOf(link));

        List<String> ingredientIds = new ArrayList<>(v.ingredientIds);
        ingredientIds.add(SymptomAnalysis.AiSuggestion.OTHER);
        properties.put("ai_suggestions", arrayOf(map(
                "type", "object",
                "properties", map(
                        "symptom", map("type", "string"),
                        "ingredient", map("type", "string"),
                        "reason", map("type", "string"),
                        "caution", map("type", "string"),
                        "ingredient_id", enumOf(ingredientIds)),
                "required", Arrays.asList("symptom", "ingredient", "reason", "caution", "ingredient_id"),
                "additionalProperties", false)));

        properties.put("taking_ingredients", arrayOf(map(
                "type", "object",
                "properties", map(
                        "raw_name", map("type", "string"),
                        "ingredient_id", enumOf(new ArrayList<>(v.ingredientNames.keySet()))),
                "required", Arrays.asList("raw_name", "ingredient_id"),
                "additionalProperties", false)));

        return JsonOutputFormat.Schema.builder()
                .putAdditionalProperty("type", JsonValue.from("object"))
                .putAdditionalProperty("properties", JsonValue.from(properties))
                .putAdditionalProperty("required", JsonValue.from(new ArrayList<>(properties.keySet())))
                .putAdditionalProperty("additionalProperties", JsonValue.from(false))
                .build();
    }

    /** 문자열 enum. 고를 이름이 없으면 enum 없이 문자열로 두고, parse에서 걸러 낸다 */
    private static Map<String, Object> enumOf(List<String> values) {
        return values.isEmpty() ? map("type", "string") : map("type", "string", "enum", values);
    }

    private static Map<String, Object> arrayOf(Map<String, Object> items) {
        return map("type", "array", "items", items);
    }

    private static Map<String, Object> map(Object... keyValues) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            m.put((String) keyValues[i], keyValues[i + 1]);
        }
        return m;
    }

    /** 응답 JSON을 읽고, 목록에 없는 이름은 버린다. 연결 대상이 목록에 없으면 unclear로 바꾼다. 파싱 실패면 null */
    static SymptomAnalysis parse(String json, Vocabulary v) {
        SymptomAnalysis result;
        try {
            result = new Gson().fromJson(json.trim(), SymptomAnalysis.class);
        } catch (JsonSyntaxException e) {
            return null;
        }
        if (result == null) {
            return null;
        }
        result.concerns = keepAllowed(result.getConcerns(), v.concerns.keySet());
        result.warnings = keepAllowed(result.getWarnings(), v.warnings.keySet());
        result.triage = keepAllowed(result.getTriage(), v.triage.keySet());
        List<SymptomAnalysis.Link> links = new ArrayList<>();
        for (SymptomAnalysis.Link link : result.getLinks()) {
            String id = link.getTargetId();
            boolean known = v.linkTargets.containsKey(id) || SymptomAnalysis.Link.NOT_LISTED.equals(id);
            links.add(known ? link
                    : new SymptomAnalysis.Link(link.getRawName(), SymptomAnalysis.Link.UNCLEAR, false));
        }
        result.links = links;
        // AI 추천은 이름이 있는 것만 최대 3개. 성분 id가 목록에 없으면 other로 바꾼다
        List<SymptomAnalysis.AiSuggestion> suggestions = new ArrayList<>();
        for (SymptomAnalysis.AiSuggestion s : result.getAiSuggestions()) {
            if (s.getIngredient().isEmpty() || suggestions.size() == MAX_AI_SUGGESTIONS) {
                continue;
            }
            String id = v.ingredientIds.contains(s.getIngredientId())
                    ? s.getIngredientId() : SymptomAnalysis.AiSuggestion.OTHER;
            suggestions.add(new SymptomAnalysis.AiSuggestion(s.getSymptom(), s.getIngredient(), s.getReason(),
                    s.getCaution(), id));
        }
        result.aiSuggestions = suggestions;
        // 이미 먹는 성분은 규칙 표 성분 id만 남긴다
        List<SymptomAnalysis.Taking> taking = new ArrayList<>();
        for (SymptomAnalysis.Taking t : result.getTakingIngredients()) {
            if (v.ingredientNames.containsKey(t.getIngredientId())) {
                taking.add(t);
            }
        }
        result.takingIngredients = taking;
        return result;
    }

    private static List<String> keepAllowed(List<String> names, java.util.Collection<String> allowed) {
        List<String> filtered = new ArrayList<>();
        for (String name : names) {
            if (allowed.contains(name) && !filtered.contains(name)) {
                filtered.add(name);
            }
        }
        return filtered;
    }
}
