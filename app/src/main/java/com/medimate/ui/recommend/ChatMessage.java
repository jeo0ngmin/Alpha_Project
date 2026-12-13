package com.medimate.ui.recommend;

import com.medimate.recommend.ProductLinks;

import java.util.ArrayList;
import java.util.List;

/** 채팅 말풍선 하나. 봇 말풍선에는 제품 사진과 링크 버튼이 붙을 수 있다 (설계문서 8-9, 8-11) */
public class ChatMessage {

    public enum Role { USER, BOT }

    final Role role;
    final String text;
    final List<ProductLinks.Link> links;
    /** 제품 사진 주소 (https). 없으면 null */
    final String imageUrl;
    /** 말풍선을 누르면 열 링크 (인기 제품). 없으면 null */
    final ProductLinks.Link tapLink;

    ChatMessage(Role role, String text) {
        this(role, text, new ArrayList<>());
    }

    ChatMessage(Role role, String text, List<ProductLinks.Link> links) {
        this(role, text, links, null, null);
    }

    /** 인기 제품 말풍선: 제품명과 사진만 보여 주고, 누르면 tapLink를 연다 */
    ChatMessage(Role role, String text, String imageUrl, ProductLinks.Link tapLink) {
        this(role, text, new ArrayList<>(), imageUrl, tapLink);
    }

    private ChatMessage(Role role, String text, List<ProductLinks.Link> links, String imageUrl,
                        ProductLinks.Link tapLink) {
        this.role = role;
        this.text = text;
        this.links = links;
        this.imageUrl = imageUrl;
        this.tapLink = tapLink;
    }
}
