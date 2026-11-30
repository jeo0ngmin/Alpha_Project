package com.medimate.ui;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;

/**
 * 기기의 글씨 크기를 크게 해 둔 사용자를 위한 배치 조정.
 * 기본 글씨 크기에서는 아무것도 바꾸지 않는다 (JE 디자인 그대로).
 */
public final class LargeText {

    /** 이 배율 이상이면 "큰 글씨"로 본다 (안드로이드 설정의 글씨 크기 '크게' 이상) */
    private static final float LARGE = 1.3f;

    private LargeText() {
    }

    public static boolean isLarge(Context context) {
        return context.getResources().getConfiguration().fontScale >= LARGE;
    }

    /**
     * 가로로 나란히 놓인 버튼 줄(버튼 – 간격 – 버튼)을 큰 글씨에서는 세로로 쌓는다.
     * 나란히 두면 버튼이 좁아 "카메라로 촬영"이 "카메라로"처럼 잘린다.
     */
    public static void stackIfLarge(LinearLayout row) {
        if (!isLarge(row.getContext())) {
            return;
        }
        float density = row.getResources().getDisplayMetrics().density;
        int buttonHeight = row.getLayoutParams().height > 0
                ? row.getLayoutParams().height : Math.round(56 * density);
        row.setOrientation(LinearLayout.VERTICAL);
        row.getLayoutParams().height = LinearLayout.LayoutParams.WRAP_CONTENT;
        for (int i = 0; i < row.getChildCount(); i++) {
            View child = row.getChildAt(i);
            LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) child.getLayoutParams();
            boolean spacer = params.weight == 0f;
            // 버튼 사이의 간격(Space)은 세로 간격으로 바꾼다
            int gap = Math.round(12 * density);
            params.width = LinearLayout.LayoutParams.MATCH_PARENT;
            params.height = spacer ? gap : buttonHeight;
            params.weight = 0f;
            child.setLayoutParams(params);
        }
        row.requestLayout();
    }
}
