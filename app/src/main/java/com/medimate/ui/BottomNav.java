package com.medimate.ui;

import android.app.Activity;
import android.graphics.Typeface;
import android.widget.ImageView;
import android.widget.TextView;

import com.medimate.R;

/** 하단 탭에서 지금 화면의 탭을 진한 색·굵은 글씨로 표시한다 (홈·복약 알림·챗봇이 같은 모양). */
public final class BottomNav {

    private BottomNav() {
    }

    public static void highlight(Activity activity, int iconId, int textId) {
        int color = activity.getColor(R.color.medimate_nav_active);
        ImageView icon = activity.findViewById(iconId);
        icon.setColorFilter(color);
        TextView text = activity.findViewById(textId);
        text.setTextColor(color);
        text.setTypeface(text.getTypeface(), Typeface.BOLD);
    }
}
