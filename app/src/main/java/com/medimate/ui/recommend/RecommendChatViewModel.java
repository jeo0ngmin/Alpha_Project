package com.medimate.ui.recommend;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.medimate.BuildConfig;
import com.medimate.data.RecommendationRepository;
import com.medimate.data.medication.MedicationRepository;
import com.medimate.data.firestore.FirestoreRecommendationRepository;
import com.medimate.recommend.ClaudeSymptomAnalyzer;
import com.medimate.recommend.KnowledgeBase;
import com.medimate.recommend.KnowledgeRule;
import com.medimate.recommend.ProductLinks;
import com.medimate.recommend.RecommendEngine;
import com.medimate.recommend.SupplementProductRepository;
import com.medimate.recommend.model.SupplementProducts;
import com.medimate.recommend.SymptomAnalysis;
import com.medimate.recommend.SymptomAnalyzer;
import com.medimate.recommend.SymptomWarning;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 영양제 추천 챗봇 (설계문서 8-2). 사용자 말 → Claude가 증상 파악 → 응급이면 바로 119 안내 →
 * (부족하면 추가 질문) → 지병·약 질문 → (약·질환 연결 확인) → 규칙 표로 성분 결정 → 답변.
 * 추천을 한 번 내면 상담이 끝나고, 다음 입력은 새 상담으로 본다.
 * 답변 뒤에 네이버 쇼핑 클릭 인기 제품 3개를 붙인다 (설계문서 8-11).
 */
public class RecommendChatViewModel extends AndroidViewModel {

    private static final String TAG = "RecommendChat";

    static final String MSG_WELCOME = "어떤 건강 고민이 있는지 말씀해 주세요. 예를 들어 \"요즘 눈이 침침하고 피곤해요\"처럼요.";
    static final String MSG_RULES_FAILED = "추천 규칙을 불러오지 못했어요.";
    /** 추천 전에 한 번 묻는다 (설계문서 8-2). 지병 때문에 생긴 증상일 수 있어서다 (예: 당뇨병성 신경병증의 손발 저림) */
    static final String MSG_HISTORY = "영양제를 알려 드리기 전에 여쭤볼게요. "
            + "평소 앓고 계신 병이 있거나 드시고 있는 약이 있으세요? 없으면 없다고 말씀해 주세요.";
    /** 복용 기록을 참고하기로 했을 때의 지병·약 질문. 기록에 없는 것만 묻는다 (설계문서 8-10) */
    static final String MSG_HISTORY_WITH_RECORDS = "네, 기록을 참고할게요. "
            + "기록 말고도 평소 앓고 계신 병이 있거나 드시고 있는 약이 있으세요? 없으면 없다고 말씀해 주세요.";
    static final String MSG_RECORDS_DECLINED = "네, 기록은 참고하지 않을게요. ";
    static final String MSG_RECORDS_AGAIN = "복용 기록을 참고할까요? 예 또는 아니요로 말씀해 주세요.";
    /** 서버 제한 (backend SupplementController): 고민 3개·20자, 드시는 것 15개·40자 */
    static final int MAX_PRODUCT_CONCERNS = 3;
    static final int MAX_CONCERN_LENGTH = 20;
    static final int MAX_AVOID = 15;
    static final int MAX_AVOID_LENGTH = 40;
    /** 한 상담에서 추가 질문을 하는 최대 횟수 (설계문서 8-2) */
    static final int MAX_FOLLOW_UPS = 2;

    private final RecommendEngine engine;
    private final List<SymptomWarning> warnings;
    /** 시작 자료의 근거 규칙. 전문가 검토 전이라 디버그 빌드에서만 읽는다 (설계문서 8-8, 정책 P10) */
    private final KnowledgeBase knowledge;
    private final RecommendReply reply;
    private final SymptomAnalyzer analyzer = new ClaudeSymptomAnalyzer();
    private final RecommendationRepository history = new FirestoreRecommendationRepository();
    private final SupplementProductRepository products = new SupplementProductRepository();

    /** 이번 상담의 대화. 추천을 내면 비운다 */
    private final List<SymptomAnalyzer.Turn> conversation = new ArrayList<>();
    private int followUps = 0;
    /** 이번 상담에서 지병·복용 약을 물었는지 */
    private boolean historyAsked = false;
    /** 이번 상담에서 약·질환 연결을 확인받았는지 */
    private boolean confirmAsked = false;
    /** 최근 복용 기록 (설계문서 8-10). 불러오는 중이면 null */
    private IntakeHistory recentIntakes = null;
    /** 이번 상담에서 복용 기록을 참고할지 물었는지 */
    private boolean recordsAsked = false;
    /** 복용 기록 질문의 답을 기다리는 중. 이 답은 Claude에 묻지 않고 앱이 예/아니요로 읽는다 */
    private boolean awaitingRecordsAnswer = false;
    /** 예/아니요를 알아듣지 못해 한 번 다시 물었는지 */
    private boolean recordsReasked = false;
    /** 이번 상담에서 복용 기록을 참고하기로 했는지. 제품을 거를 때도 기록을 쓴다 (설계문서 8-11) */
    private boolean recordsUsed = false;

    private final List<ChatMessage> messages = new ArrayList<>();
    private final MutableLiveData<List<ChatMessage>> messagesLive = new MutableLiveData<>();
    private final MutableLiveData<Boolean> isLoading = new MutableLiveData<>(false);
    private final MutableLiveData<String> speak = new MutableLiveData<>();

    public RecommendChatViewModel(@NonNull Application application) {
        super(application);
        engine = loadEngine(application);
        warnings = loadWarnings(application);
        knowledge = BuildConfig.DEBUG ? loadKnowledge(application) : KnowledgeBase.empty();
        reply = engine == null ? null : new RecommendReply(engine, warnings, knowledge);
        bot(engine == null ? MSG_RULES_FAILED : MSG_WELCOME);
        loadRecentIntakes();
    }

    /** 최근 복용 기록을 미리 불러 둔다. 질문할 때까지 못 받으면 묻지 않고 넘어간다 */
    private void loadRecentIntakes() {
        recentIntakes = null;
        MedicationRepository.get(getApplication()).loadRecentTaken(IntakeHistory.DAYS,
                records -> recentIntakes = IntakeHistory.of(records));
    }

    public LiveData<List<ChatMessage>> getMessages() {
        return messagesLive;
    }

    public LiveData<Boolean> getIsLoading() {
        return isLoading;
    }

    /** 마지막 봇 답변. 화면이 TTS로 읽어 준다 */
    public LiveData<String> getSpeak() {
        return speak;
    }

    public void send(String userText) {
        String text = userText.trim();
        if (text.isEmpty() || engine == null || Boolean.TRUE.equals(isLoading.getValue())) {
            return;
        }
        messages.add(new ChatMessage(ChatMessage.Role.USER, text));
        messagesLive.setValue(messages);
        if (awaitingRecordsAnswer) {
            answerRecords(text);
            return;
        }
        isLoading.setValue(true);
        conversation.add(new SymptomAnalyzer.Turn(true, text));

        analyzer.analyze(conversation, vocabulary(), new SymptomAnalyzer.Callback() {
            @Override
            public void onResult(SymptomAnalysis analysis) {
                isLoading.setValue(false);
                handle(analysis);
            }

            @Override
            public void onError(String message) {
                isLoading.setValue(false);
                // 실패한 말은 대화에서 빼서, 다시 말하면 그 말로 이어 가게 한다
                conversation.remove(conversation.size() - 1);
                bot(message);
            }
        });
    }

    /**
     * 응급이면 바로 119 안내. 정보가 부족하면 추가 질문, 추천할 항목이 정해졌으면 지병·복용 약을 묻고,
     * 규칙에 걸릴 수 있는 약·질환 연결은 사용자에게 확인받은 뒤 답변하고 상담을 끝낸다.
     */
    void handle(SymptomAnalysis analysis) {
        // 응급 안내 표는 모든 빌드에서, 시작 자료 응급 규칙은 디버그 빌드에서 본다
        String emergencyWarnings = reply.emergencyWarningText(analysis);
        if (!emergencyWarnings.isEmpty()) {
            finish(emergencyWarnings);
            return;
        }
        List<KnowledgeRule> emergency = reply.emergencyRules(analysis);
        if (!emergency.isEmpty()) {
            finish(reply.emergencyText(emergency));
            return;
        }
        String question = analysis.getFollowUpQuestion();
        if (analysis.needsMoreInfo() && !question.isEmpty() && followUps < MAX_FOLLOW_UPS) {
            followUps++;
            ask(question);
            return;
        }
        boolean medical = !reply.medicalRules(analysis).isEmpty();
        boolean hasCandidates = reply.hasCandidates(analysis);
        // 지병·약을 묻기 전에, 앱에 최근 복용 기록이 있으면 참고할지 먼저 묻는다 (설계문서 8-10)
        if (!medical && hasCandidates && !historyAsked && !recordsAsked
                && recentIntakes != null && !recentIntakes.isEmpty()) {
            recordsAsked = true;
            awaitingRecordsAnswer = true;
            ask(recentIntakes.question());
            return;
        }
        if (!medical && hasCandidates && !historyAsked) {
            historyAsked = true;
            ask(MSG_HISTORY);
            return;
        }
        List<SymptomAnalysis.Link> toConfirm = reply.linksToConfirm(analysis);
        if (!medical && !toConfirm.isEmpty() && !confirmAsked) {
            confirmAsked = true;
            ask(reply.confirmQuestion(toConfirm));
            return;
        }
        String answer = reply.build(analysis);
        List<String> ingredients = reply.recommendedIngredients(analysis);
        // 추천 기록 (설계문서 10-2 D3). 대화 본문·지병·복용 약은 남기지 않는다
        history.save(recordedConcerns(analysis), ingredients);
        List<String> concerns = limit(reply.productConcerns(analysis), MAX_PRODUCT_CONCERNS, MAX_CONCERN_LENGTH);
        if (ingredients.isEmpty() || concerns.isEmpty()) {
            finish(answer);
            return;
        }
        // 드시는 것: 말한 약·이미 먹는 성분 + 참고하기로 한 복용 기록 (설계문서 8-11)
        List<String> avoid = new ArrayList<>(reply.productAvoid(analysis));
        if (recordsUsed && recentIntakes != null) {
            avoid.addAll(recentIntakes.names());
        }
        avoid = limit(new ArrayList<>(new java.util.LinkedHashSet<>(avoid)), MAX_AVOID, MAX_AVOID_LENGTH);
        endConsultation();
        // 인기 제품을 받은 뒤 제품과 안내를 함께 보여 주고 이어서 한 번만 읽는다
        // (TTS가 새 문장에 앞 문장을 끊기 때문, 설계문서 8-11)
        String footer = reply.productFooter(analysis);
        isLoading.setValue(true);
        products.load(concerns, avoid, result -> showProducts(answer, footer, ingredients, result));
    }

    /** 앞에서 n개, 길이가 넘는 이름은 뺀다 (서버 제한: 설계문서 8-11) */
    static List<String> limit(List<String> names, int n, int maxLength) {
        List<String> result = new ArrayList<>();
        for (String name : names) {
            String t = name == null ? "" : name.trim();
            if (!t.isEmpty() && t.length() <= maxLength && result.size() < n) {
                result.add(t);
            }
        }
        return result;
    }

    /**
     * 인기 제품을 받으면 성분 추천 설명 없이 제품 말풍선 1~3위(순위·제품명·사진) → 안내(footer)만 보여 준다
     * (2026-12-07 사용자 요청, 설계문서 8-11). 제품을 못 받으면 성분 추천 답변과 성분 네이버 검색 버튼으로 대신한다.
     */
    private void showProducts(String answer, String footer, List<String> ingredients, SupplementProducts result) {
        isLoading.setValue(false);
        List<SupplementProducts.Item> items = result == null ? new ArrayList<>() : result.getItems();
        String spoken;
        if (items.isEmpty()) {
            messages.add(new ChatMessage(ChatMessage.Role.BOT, answer));
            messages.add(new ChatMessage(ChatMessage.Role.BOT, ProductText.FALLBACK,
                    ProductLinks.forIngredients(ingredients)));
            spoken = answer + "\n" + ProductText.FALLBACK;
        } else {
            for (SupplementProducts.Item item : items) {
                messages.add(new ChatMessage(ChatMessage.Role.BOT, ProductText.card(item),
                        item.imageUrl, ProductLinks.forProduct(item)));
            }
            messages.add(new ChatMessage(ChatMessage.Role.BOT, footer));
            spoken = ProductText.spoken(items) + "\n" + footer;
        }
        messagesLive.setValue(messages);
        speak.setValue(spoken);
    }

    /** 규칙 표의 고민 + 규칙 표에 없어 AI가 성분을 고른 증상 */
    static List<String> recordedConcerns(SymptomAnalysis analysis) {
        java.util.Set<String> names = new java.util.LinkedHashSet<>(analysis.getConcerns());
        for (SymptomAnalysis.AiSuggestion s : analysis.getAiSuggestions()) {
            if (!s.getSymptom().isEmpty()) {
                names.add(s.getSymptom());
            }
        }
        return new ArrayList<>(names);
    }

    /**
     * 복용 기록 질문의 답. "예"면 기록을 사용자 말 뒤에 붙여 Claude가 약으로 다루게 하고, 이어서 지병·약을 묻는다.
     * 알아듣지 못하면 한 번 다시 묻고, 그래도 모르면 참고하지 않는다 (동의한 경우에만 기록을 보낸다).
     */
    private void answerRecords(String text) {
        IntakeHistory.Answer answer = IntakeHistory.answer(text);
        if (answer == IntakeHistory.Answer.UNKNOWN && !recordsReasked) {
            recordsReasked = true;
            bot(MSG_RECORDS_AGAIN);
            return;
        }
        awaitingRecordsAnswer = false;
        boolean use = answer == IntakeHistory.Answer.YES && recentIntakes != null;
        recordsUsed = use;
        conversation.add(new SymptomAnalyzer.Turn(true, use ? text + "\n\n" + recentIntakes.promptNote() : text));
        historyAsked = true;
        ask(use ? MSG_HISTORY_WITH_RECORDS : MSG_RECORDS_DECLINED + MSG_HISTORY);
    }

    private void ask(String question) {
        conversation.add(new SymptomAnalyzer.Turn(false, question));
        bot(question);
    }

    /** 답변을 내고 상담을 끝낸다 */
    private void finish(String text) {
        endConsultation();
        bot(text);
    }

    /** 다음 입력은 새 상담으로 본다 */
    private void endConsultation() {
        conversation.clear();
        followUps = 0;
        historyAsked = false;
        confirmAsked = false;
        recordsAsked = false;
        awaitingRecordsAnswer = false;
        recordsReasked = false;
        recordsUsed = false;
        // 상담 사이에 새로 기록한 복용도 다음 상담에 반영한다
        loadRecentIntakes();
    }

    private void bot(String text) {
        messages.add(new ChatMessage(ChatMessage.Role.BOT, text));
        messagesLive.setValue(messages);
        speak.setValue(text);
    }

    private SymptomAnalyzer.Vocabulary vocabulary() {
        Map<String, String> warningScopes = new LinkedHashMap<>();
        for (SymptomWarning warning : warnings) {
            warningScopes.put(warning.getId(), (warning.isEmergency() ? "[응급] " : "") + warning.getSymptoms());
        }
        return new SymptomAnalyzer.Vocabulary(engine.concernScopes(), warningScopes,
                knowledge.triageScopes(), knowledge.linkTargets(), knowledge.ingredientIds(),
                engine.ingredientNames());
    }

    private static RecommendEngine loadEngine(Application application) {
        try (Reader reader = asset(application, "supplement_rules.json")) {
            return RecommendEngine.load(reader);
        } catch (IOException | RuntimeException e) {
            android.util.Log.e(TAG, "supplement_rules.json 읽기 실패", e);
            return null;
        }
    }

    /** 병원 안내 표. 읽지 못하면 안내 없이 진행한다 */
    private static List<SymptomWarning> loadWarnings(Application application) {
        try (Reader reader = asset(application, "symptom_warnings.json")) {
            return SymptomWarning.load(reader);
        } catch (IOException | RuntimeException e) {
            android.util.Log.e(TAG, "symptom_warnings.json 읽기 실패", e);
            return new ArrayList<>();
        }
    }

    /** 근거 규칙. 읽지 못하면 규칙 없이 진행한다 */
    private static KnowledgeBase loadKnowledge(Application application) {
        try (Reader rules = asset(application, "knowledge_rules.jsonl");
             Reader sources = asset(application, "knowledge_sources.json");
             Reader terms = asset(application, "knowledge_terms.json")) {
            KnowledgeBase loaded = KnowledgeBase.load(rules, sources, terms);
            // 검토 전 규칙을 쓰고 있다는 표시는 사용자 답변이 아니라 개발 로그에만 남긴다 (2026-10-30 사용자 요청)
            android.util.Log.i(TAG, "약사·의사 검토 전 근거 규칙 사용 중 (" + KnowledgeBase.VERSION + ", 디버그 빌드)");
            return loaded;
        } catch (IOException | RuntimeException e) {
            android.util.Log.e(TAG, "근거 규칙 읽기 실패", e);
            return KnowledgeBase.empty();
        }
    }

    private static Reader asset(Application application, String name) throws IOException {
        return new InputStreamReader(application.getAssets().open(name), StandardCharsets.UTF_8);
    }
}
