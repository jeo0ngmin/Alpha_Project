package com.medimate.ui;

import android.view.View;

import com.google.android.material.snackbar.Snackbar;
import com.medimate.tts.TtsManager;

/**
 * 안내를 화면(아래 띠)과 음성으로 함께 알린다.
 * 음성만 내면 소리를 끈 사용자나 청각이 불편한 사용자는 눌러도 아무 일이 없는 것처럼 보인다.
 */
public final class Notice {

    private Notice() {
    }

    public static void say(View root, TtsManager tts, String message) {
        if (message == null || message.isEmpty()) {
            return;
        }
        Snackbar.make(root, message, Snackbar.LENGTH_LONG).show();
        tts.speak(message);
    }
}
