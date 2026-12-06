package com.medimate.model;

import java.io.Serializable;

/**
 * 화면에 보여 줄 약 한 개 (README 6-3). 이름·용법은 OCR 원문(GPT 정리), 설명·주의사항은 e약은요.
 * 화면용·낭독용 분리와 낭독 문장 변환은 2차.
 */
public class Drug implements Serializable {

    public static final String NO_OFFICIAL_INFO = "공식 정보를 찾지 못했어요";

    private final String name;         // e약은요 itemName으로 교정된 이름. 못 찾으면 OCR 표기
    private final String entpName;     // 업체명 (없으면 "")
    private final String itemSeq;      // 품목기준코드 (없으면 "")
    private final String dosage;       // OCR 원문의 용법
    private final String storage;      // OCR 원문 우선, 없으면 e약은요 보관법
    private final String description;  // e약은요 효능
    private final String warning;      // e약은요 경고 + 주의사항 (허가정보면 중요한 항목만)
    private final String warningFull;  // 허가정보 주의사항 원문 전체. 고른 것이 없으면 ""
    private final String ingredient;   // 허가정보 원료성분. 없으면 ""
    private String imageUrl = "";      // 식약처 낱알 사진 주소. 알약 분석 결과에서만 채운다
    private String descriptionFull = ""; // 서버가 설명을 짧은 목록으로 줄였을 때의 원문 ("전체 보기")
    private String ingredientFull = "";  // 서버가 성분을 줄였을 때의 원문

    public Drug(String name, String entpName, String itemSeq, String dosage, String storage,
                String description, String warning) {
        this(name, entpName, itemSeq, dosage, storage, description, warning, "");
    }

    public Drug(String name, String entpName, String itemSeq, String dosage, String storage,
                String description, String warning, String warningFull) {
        this(name, entpName, itemSeq, dosage, storage, description, warning, warningFull, "");
    }

    public Drug(String name, String entpName, String itemSeq, String dosage, String storage,
                String description, String warning, String warningFull, String ingredient) {
        this.name = name;
        this.entpName = entpName;
        this.itemSeq = itemSeq;
        this.dosage = dosage;
        this.storage = storage;
        this.description = description;
        this.warning = warning;
        this.warningFull = warningFull == null ? "" : warningFull;
        this.ingredient = ingredient == null ? "" : ingredient;
    }

    /** 식약처 낱알 사진 주소를 붙인 복사본. 알약 분석 결과 화면이 사진을 보여 줄 때 쓴다 */
    public Drug withImageUrl(String url) {
        Drug copy = copy();
        copy.imageUrl = url == null ? "" : url.trim();
        return copy;
    }

    /** 짧게 줄인 설명·성분의 원문을 붙인 복사본. 없으면 "" */
    public Drug withFullTexts(String descriptionFull, String ingredientFull) {
        Drug copy = copy();
        copy.descriptionFull = descriptionFull == null ? "" : descriptionFull.trim();
        copy.ingredientFull = ingredientFull == null ? "" : ingredientFull.trim();
        return copy;
    }

    private Drug copy() {
        Drug copy = new Drug(name, entpName, itemSeq, dosage, storage, description, warning, warningFull, ingredient);
        copy.imageUrl = imageUrl;
        copy.descriptionFull = descriptionFull;
        copy.ingredientFull = ingredientFull;
        return copy;
    }

    /** 약 설명 원문 ("전체 보기"). 설명을 줄이지 않았으면 "" */
    public String getDescriptionFull() {
        return descriptionFull == null ? "" : descriptionFull;
    }

    /** 약 성분 원문 ("전체 보기"). 줄이지 않았으면 "" */
    public String getIngredientFull() {
        return ingredientFull == null ? "" : ingredientFull;
    }

    /** 없으면 "" */
    public String getImageUrl() {
        return imageUrl == null ? "" : imageUrl;
    }

    public String getName() {
        return name;
    }

    public String getEntpName() {
        return entpName;
    }

    public String getItemSeq() {
        return itemSeq;
    }

    public String getDosage() {
        return dosage;
    }

    public String getStorage() {
        return storage;
    }

    public String getDescription() {
        return description;
    }

    public String getWarning() {
        return warning;
    }

    /** 주의사항 원문 전체("전체 보기"). 없으면 "" */
    public String getWarningFull() {
        return warningFull;
    }

    /** 약 성분 (식약처 허가정보의 원료성분). 없으면 "" */
    public String getIngredient() {
        return ingredient;
    }

    /** e약은요에서 찾았는지 */
    public boolean hasOfficialInfo() {
        return !itemSeq.isEmpty();
    }
}
