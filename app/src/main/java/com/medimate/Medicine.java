package com.medimate;

public class Medicine {

    private String name;
    private String info;
    /** 식약처 낱알 사진 주소. 없으면 "" (아이콘을 보여 준다) */
    private String imageUrl = "";

    public Medicine(String name, String info) {
        this.name = name;
        this.info = info;
    }

    public Medicine(String name, String info, String imageUrl) {
        this(name, info);
        this.imageUrl = imageUrl == null ? "" : imageUrl;
    }

    public String getImageUrl() {
        return imageUrl;
    }

    public String getName() {
        return name;
    }

    public String getInfo() {
        return info;
    }
}
