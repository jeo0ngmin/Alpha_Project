package com.medimate.ui.camera;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * 카메라 미리보기 위에 그리는 촬영 가이드 틀. 틀 바깥은 어둡게, 틀은 흰 테두리.
 * 알약은 가운데 정사각형(알약 하나가 틀을 채우도록), 약봉투는 가로로 긴 직사각형(봉투는 보통 가로가 길다).
 * 안내 글은 화면 읽기 프로그램도 읽을 수 있게 레이아웃의 글자 칸에 따로 둔다.
 */
public class GuideOverlayView extends View {

    public static final int MODE_PILL = 0;
    public static final int MODE_BAG = 1;
    /** 약봉투 틀의 가로:세로 비율 */
    static final float BAG_ASPECT = 1.4f;

    private final Paint dim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint frame = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cross = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final Path outside = new Path();
    private int mode = MODE_PILL;

    public GuideOverlayView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        float dp = getResources().getDisplayMetrics().density;
        dim.setColor(0x99000000);
        frame.setColor(Color.WHITE);
        frame.setStyle(Paint.Style.STROKE);
        frame.setStrokeWidth(4 * dp);
        cross.setColor(0xCCFFFFFF);
        cross.setStrokeWidth(2 * dp);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public void setMode(int mode) {
        this.mode = mode;
        invalidate();
    }

    /** 틀의 위치 (뷰 크기 w×h 기준). 알약은 가운데 정사각형, 약봉투는 화면 폭을 거의 채우는 가로 직사각형 */
    static RectF guideRect(int mode, int w, int h) {
        float cx = w / 2f;
        if (mode == MODE_BAG) {
            float cy = h * 0.48f;
            // 화면은 세로로 든 채 봉투를 가로로 놓고 찍는다. 폭을 최대한 써야 글자가 크게 찍힌다
            float bw = w * 0.92f;
            float bh = Math.min(bw / BAG_ASPECT, h * 0.56f);
            return new RectF(cx - bw / 2, cy - bh / 2, cx + bw / 2, cy + bh / 2);
        }
        float cy = h * 0.46f;
        float side = Math.min(w, h) * 0.62f;
        return new RectF(cx - side / 2, cy - side / 2, cx + side / 2, cy + side / 2);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        box.set(guideRect(mode, getWidth(), getHeight()));
        float dp = getResources().getDisplayMetrics().density;
        float radius = (mode == MODE_PILL ? 28 : 16) * dp;
        outside.reset();
        outside.setFillType(Path.FillType.EVEN_ODD);
        outside.addRect(0, 0, getWidth(), getHeight(), Path.Direction.CW);
        outside.addRoundRect(box, radius, radius, Path.Direction.CW);
        canvas.drawPath(outside, dim);
        canvas.drawRoundRect(box, radius, radius, frame);
        if (mode == MODE_PILL) {
            // 알약을 놓을 가운데 표시
            float arm = 14 * dp;
            canvas.drawLine(box.centerX() - arm, box.centerY(), box.centerX() + arm, box.centerY(), cross);
            canvas.drawLine(box.centerX(), box.centerY() - arm, box.centerX(), box.centerY() + arm, cross);
        }
    }
}
