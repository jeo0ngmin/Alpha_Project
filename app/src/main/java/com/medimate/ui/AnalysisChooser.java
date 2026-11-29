package com.medimate.ui;

import android.app.Activity;
import android.content.Intent;

import com.medimate.BagCaptureActivity;
import com.medimate.PillCaptureActivity;
import com.medimate.R;
import com.medimate.tts.TtsManager;

/** 하단 "분석" 탭: 알약 분석과 약 봉투 분석 중에서 고르게 한다. */
public final class AnalysisChooser {

    private AnalysisChooser() {
    }

    public static void show(Activity activity, TtsManager tts) {
        String title = activity.getString(R.string.analysis_choice_title);
        String message = activity.getString(R.string.analysis_choice_message);
        tts.speak(title + " " + message);
        new LargeDialog(activity, title, message)
                .button(R.string.analysis_choice_pill, () ->
                        activity.startActivity(new Intent(activity, PillCaptureActivity.class)))
                .button(R.string.analysis_choice_bag, () ->
                        activity.startActivity(new Intent(activity, BagCaptureActivity.class)))
                .button(R.string.analysis_choice_cancel, null)
                .show();
    }
}
