package com.medimate.ui;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;

public class PillPhotoTest {

    private static final int BG = 0xFFA4C0EB;     // 식약처 사진의 연한 파란 배경
    private static final int WHITE = 0xFFFFFFFF;
    private static final int BLACK = 0xFF000000;

    private static int[] canvas(int w, int h) {
        int[] pixels = new int[w * h];
        Arrays.fill(pixels, BG);
        return pixels;
    }

    private static void rect(int[] pixels, int w, int x0, int y0, int x1, int y1, int color) {
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                pixels[y * w + x] = color;
            }
        }
    }

    @Test
    public void roundPillsSideBySideKeepTheLeftOne() {
        int w = 390;
        int h = 213;
        int[] pixels = canvas(w, h);
        rect(pixels, w, 35, 18, 185, 165, WHITE);    // 앞면
        rect(pixels, w, 208, 18, 357, 165, WHITE);   // 뒷면
        rect(pixels, w, 27, 18, 28, 165, BLACK);     // 세로 눈금선
        rect(pixels, w, 35, 176, 185, 177, BLACK);   // 가로 눈금선
        int[] box = PillPhoto.frontBox(pixels, w, h);
        assertTrue("앞면 전체를 담아야 한다",
                box[0] <= 35 && box[1] <= 18 && box[0] + box[2] > 185 && box[1] + box[3] > 165);
        assertTrue("뒷면은 들어오면 안 된다", box[0] + box[2] <= 208);
    }

    @Test
    public void longPillAtBottomLeftIsNotCutInHalf() {
        // 캡슐: 앞면이 왼쪽 아래에서 사진 절반을 넘어가고, 뒷면은 오른쪽 위에 있다
        int w = 390;
        int h = 213;
        int[] pixels = canvas(w, h);
        rect(pixels, w, 35, 92, 240, 164, WHITE);    // 앞면 (가운데 195를 넘는다)
        rect(pixels, w, 172, 10, 376, 82, WHITE);    // 뒷면
        int[] box = PillPhoto.frontBox(pixels, w, h);
        assertTrue("긴 약 앞면 전체를 담아야 한다",
                box[0] <= 35 && box[0] + box[2] > 240 && box[1] <= 92 && box[1] + box[3] > 164);
        assertTrue("위쪽 뒷면은 들어오면 안 된다", box[1] > 82);
    }

    @Test
    public void photoWithoutAPillIsKeptWhole() {
        int w = 200;
        int h = 100;
        int[] pixels = canvas(w, h);
        rect(pixels, w, 20, 20, 21, 80, BLACK);      // 눈금선만 있다
        assertArrayEquals(new int[]{0, 0, w, h}, PillPhoto.frontBox(pixels, w, h));
        assertArrayEquals(new int[]{0, 0, 4, 4}, PillPhoto.frontBox(new int[16], 4, 4));
    }
}
