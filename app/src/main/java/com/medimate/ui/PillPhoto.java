package com.medimate.ui;

import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.bitmap_recycle.BitmapPool;
import com.bumptech.glide.load.resource.bitmap.BitmapTransformation;
import com.bumptech.glide.load.resource.bitmap.RoundedCorners;
import com.bumptech.glide.request.target.CustomViewTarget;
import com.bumptech.glide.request.transition.Transition;
import com.medimate.R;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 약 아이콘 자리(동그란 배경 안의 작은 캡슐 그림)에 식약처 낱알 사진을 넣는다.
 * 사진이 없거나 받지 못하면 원래 캡슐 아이콘을 그대로 둔다. 화면 배치(자리와 크기)는 바꾸지 않는다.
 */
public final class PillPhoto {

    /** 사진 모서리를 둥글리는 반지름 (dp) */
    private static final int CORNER_DP = 14;

    private PillPhoto() {
    }

    /**
     * @param icon 동그란 배경(FrameLayout) 안에 가운데 놓인 아이콘 ImageView
     * @param url  식약처 낱알 사진 주소. 비어 있으면 아이콘으로 되돌린다
     */
    public static void into(ImageView icon, @Nullable String url) {
        // 목록에서 재사용되는 칸일 수 있으므로 먼저 아이콘 상태로 되돌린다
        Glide.with(icon).clear(icon);
        showIcon(icon);
        if (url == null || url.trim().isEmpty()) {
            return;
        }
        int corner = Math.round(CORNER_DP * icon.getResources().getDisplayMetrics().density);
        Glide.with(icon)
                .load(url.trim())
                .transform(new FrontSide(), new RoundedCorners(corner))
                .into(new CustomViewTarget<ImageView, Drawable>(icon) {
                    @Override
                    public void onResourceReady(@NonNull Drawable photo, @Nullable Transition<? super Drawable> t) {
                        showPhoto(icon, photo);
                    }

                    @Override
                    public void onLoadFailed(@Nullable Drawable errorDrawable) {
                        showIcon(icon);
                    }

                    @Override
                    protected void onResourceCleared(@Nullable Drawable placeholder) {
                        showIcon(icon);
                    }
                });
    }

    /**
     * 아이콘 자리를 사진으로 채운다. 동그랗게 자르면 알약 가장자리가 잘리므로(실제 기기에서 확인),
     * 앞면 사진 전체가 보이게 맞춰 넣고 동그란 배경은 잠시 숨긴다.
     */
    private static void showPhoto(ImageView icon, Drawable photo) {
        remember(icon);
        ViewGroup.LayoutParams params = icon.getLayoutParams();
        params.width = ViewGroup.LayoutParams.MATCH_PARENT;
        params.height = ViewGroup.LayoutParams.MATCH_PARENT;
        icon.setLayoutParams(params);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        icon.setImageDrawable(photo);
        icon.setContentDescription(icon.getContext().getString(R.string.pill_reference_photo));
        View circle = (View) icon.getParent();
        if (circle != null) {
            circle.setBackground(null);
        }
    }

    private static void showIcon(ImageView icon) {
        remember(icon);
        Original original = (Original) icon.getTag(R.id.tag_pill_icon_original);
        ViewGroup.LayoutParams params = icon.getLayoutParams();
        if (params.width != original.width || params.height != original.height) {
            params.width = original.width;
            params.height = original.height;
            icon.setLayoutParams(params);
        }
        icon.setScaleType(original.scaleType);
        icon.setImageResource(R.drawable.ic_capsule);
        icon.setContentDescription(icon.getContext().getString(R.string.medicine_icon));
        View circle = (View) icon.getParent();
        if (circle != null && circle.getBackground() == null) {
            circle.setBackground(original.circle);
        }
    }

    /** 레이아웃에 적힌 아이콘 상태를 한 번 기억해 둔다 (사진을 못 받으면 그대로 되돌린다) */
    private static void remember(ImageView icon) {
        if (icon.getTag(R.id.tag_pill_icon_original) != null) {
            return;
        }
        Original original = new Original();
        ViewGroup.LayoutParams params = icon.getLayoutParams();
        original.width = params.width;
        original.height = params.height;
        original.scaleType = icon.getScaleType();
        View circle = (View) icon.getParent();
        original.circle = circle == null ? null : circle.getBackground();
        icon.setTag(R.id.tag_pill_icon_original, original);
    }

    private static final class Original {
        int width;
        int height;
        ImageView.ScaleType scaleType;
        Drawable circle;
    }

    /**
     * 식약처 낱알 사진(연한 단색 배경에 앞면과 뒷면)에서 앞면 알약만 잘라 낸다.
     * 둥근 약은 앞·뒤가 좌우로 나란하고, 긴 약(캡슐·장방형)은 앞면이 왼쪽 아래, 뒷면이 오른쪽 위에 있다.
     * 그래서 사진을 반으로 나누면 긴 약이 잘린다. 배경과 색이 다른 덩어리를 찾아 가장 왼쪽의 큰 덩어리(앞면)를 쓴다.
     * 알약을 찾지 못하면 사진 전체를 그대로 쓴다.
     */
    static final class FrontSide extends BitmapTransformation {
        private static final byte[] ID = "com.medimate.ui.PillPhoto.FrontSide.v3".getBytes(StandardCharsets.UTF_8);

        @Override
        protected Bitmap transform(@NonNull BitmapPool pool, @NonNull Bitmap source, int outWidth, int outHeight) {
            int w = source.getWidth();
            int h = source.getHeight();
            int[] pixels = new int[w * h];
            source.getPixels(pixels, 0, w, 0, 0, w, h);
            int[] box = frontBox(pixels, w, h);
            if (box[2] == w && box[3] == h) {
                return source;
            }
            return Bitmap.createBitmap(source, box[0], box[1], box[2], box[3]);
        }

        @Override
        public void updateDiskCacheKey(@NonNull MessageDigest messageDigest) {
            messageDigest.update(ID);
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof FrontSide;
        }

        @Override
        public int hashCode() {
            return FrontSide.class.hashCode();
        }
    }

    /** 배경과 이만큼 색이 다르면 배경이 아니라고 본다 (RGB 차이의 합) */
    private static final int COLOR_DIFF = 60;
    /** 알약으로 볼 덩어리의 최소 넓이 (사진 넓이 대비) */
    private static final double MIN_AREA = 0.015;
    /** 눈금선·글자처럼 속이 빈 덩어리를 거르는 기준 (덩어리 넓이 / 둘러싼 네모 넓이) */
    private static final double MIN_FILL = 0.5;

    /**
     * {x, y, 너비, 높이}: 앞면 알약을 여백과 함께 담는 네모. 찾지 못하면 사진 전체.
     * pixels: ARGB, 가로 w × 세로 h. 안드로이드 클래스를 쓰지 않아 테스트하기 쉽다.
     */
    static int[] frontBox(int[] pixels, int w, int h) {
        int[] whole = {0, 0, w, h};
        if (w < 8 || h < 8) {
            return whole;
        }
        int bg = background(pixels, w, h);
        boolean[] seen = new boolean[w * h];
        int[] stack = new int[w * h];
        long imageArea = (long) w * h;
        int bestArea = 0;
        List<int[]> pills = new ArrayList<>();  // {넓이, 왼쪽, 위, 오른쪽, 아래}
        for (int start = 0; start < pixels.length; start++) {
            if (seen[start] || !differs(pixels[start], bg)) {
                continue;
            }
            int top = 0;
            stack[top++] = start;
            seen[start] = true;
            int area = 0;
            int left = w;
            int right = 0;
            int up = h;
            int down = 0;
            while (top > 0) {
                int p = stack[--top];
                int x = p % w;
                int y = p / w;
                area++;
                left = Math.min(left, x);
                right = Math.max(right, x);
                up = Math.min(up, y);
                down = Math.max(down, y);
                if (x > 0 && !seen[p - 1] && differs(pixels[p - 1], bg)) {
                    seen[p - 1] = true;
                    stack[top++] = p - 1;
                }
                if (x < w - 1 && !seen[p + 1] && differs(pixels[p + 1], bg)) {
                    seen[p + 1] = true;
                    stack[top++] = p + 1;
                }
                if (y > 0 && !seen[p - w] && differs(pixels[p - w], bg)) {
                    seen[p - w] = true;
                    stack[top++] = p - w;
                }
                if (y < h - 1 && !seen[p + w] && differs(pixels[p + w], bg)) {
                    seen[p + w] = true;
                    stack[top++] = p + w;
                }
            }
            long boxArea = (long) (right - left + 1) * (down - up + 1);
            if (area >= MIN_AREA * imageArea && area >= MIN_FILL * boxArea && boxArea < 0.9 * imageArea) {
                pills.add(new int[]{area, left, up, right, down});
                bestArea = Math.max(bestArea, area);
            }
        }
        int[] front = null;
        for (int[] pill : pills) {
            // 가장 큰 덩어리와 비슷한 크기인 것 중 가장 왼쪽에 있는 것이 앞면이다
            if (pill[0] >= 0.4 * bestArea && (front == null || pill[1] + pill[3] < front[1] + front[3])) {
                front = pill;
            }
        }
        if (front == null) {
            return whole;
        }
        // 여백은 짧은 변 기준으로 잡는다. 긴 변 기준이면 긴 약에서 바로 위의 뒷면 알약이 같이 들어온다
        int margin = Math.max(2, Math.round(0.08f * Math.min(front[3] - front[1], front[4] - front[2])));
        int x0 = Math.max(0, front[1] - margin);
        int y0 = Math.max(0, front[2] - margin);
        int x1 = Math.min(w - 1, front[3] + margin);
        int y1 = Math.min(h - 1, front[4] + margin);
        return new int[]{x0, y0, x1 - x0 + 1, y1 - y0 + 1};
    }

    /** 배경색: 네 귀퉁이 색의 채널별 중앙값 */
    private static int background(int[] pixels, int w, int h) {
        int[] corners = {pixels[w + 1], pixels[2 * w - 2], pixels[(h - 2) * w + 1], pixels[(h - 1) * w - 2]};
        int color = 0;
        for (int shift = 16; shift >= 0; shift -= 8) {
            int[] values = new int[4];
            for (int i = 0; i < 4; i++) {
                values[i] = (corners[i] >> shift) & 0xFF;
            }
            Arrays.sort(values);
            color |= ((values[1] + values[2]) / 2) << shift;
        }
        return color;
    }

    private static boolean differs(int pixel, int bg) {
        int dr = Math.abs(((pixel >> 16) & 0xFF) - ((bg >> 16) & 0xFF));
        int dg = Math.abs(((pixel >> 8) & 0xFF) - ((bg >> 8) & 0xFF));
        int db = Math.abs((pixel & 0xFF) - (bg & 0xFF));
        return dr + dg + db > COLOR_DIFF;
    }
}
