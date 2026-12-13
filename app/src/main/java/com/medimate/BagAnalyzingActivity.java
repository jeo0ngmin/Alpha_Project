package com.medimate;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.util.Log;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.button.MaterialButton;
import com.medimate.tts.TtsManager;
import com.medimate.ui.EdgeToEdgeHelper;
import com.medimate.ui.scan.ScanViewModel;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 약봉투 분석 중. 알약 분석 중 화면(PillAnalyzingActivity)과 같은 화면을 쓴다.
 * 사진을 서버 약봉투 인식으로 보내고, 끝나면 분석 결과(OcrResultActivity)를 연다.
 */
public class BagAnalyzingActivity extends AppCompatActivity {

    private static final String EXTRA_IMAGE_PATH = "bag_image_path";
    private static final String TAG = "BagAnalyzingActivity";
    private static final String MSG_LOAD_FAILED = "사진을 불러오지 못했어요. 다시 찍어 주세요.";

    private final ExecutorService decoder = Executors.newSingleThreadExecutor();
    private TtsManager tts;
    private ScanViewModel viewModel;
    private TextView description;
    private File imageFile;

    /** jpegFile: ImageCompressor로 줄인 사진을 담아 둔 앱 캐시 파일. 이 화면을 닫을 때 지운다 */
    public static Intent newIntent(Context context, File jpegFile) {
        return new Intent(context, BagAnalyzingActivity.class)
                .putExtra(EXTRA_IMAGE_PATH, jpegFile.getAbsolutePath());
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_pill_analyzing);
        EdgeToEdgeHelper.padForSystemBars(findViewById(R.id.pill_analyzing_root));

        ImageButton btnBack = findViewById(R.id.btn_back);
        ImageView imgAnalysisTarget = findViewById(R.id.img_analysis_target);
        MaterialButton btnCancelAnalysis = findViewById(R.id.btn_cancel_analysis);
        TextView title = findViewById(R.id.tv_title);
        TextView headline = findViewById(R.id.tv_analysis_headline);
        description = findViewById(R.id.tv_analysis_description);
        tts = new TtsManager(this);

        title.setText(R.string.bag_analyzing_title);
        headline.setText(R.string.bag_analyzing_headline);
        description.setText(R.string.bag_analyzing_description);
        imgAnalysisTarget.setContentDescription(getString(R.string.medicine_bag_image));

        String path = getIntent().getStringExtra(EXTRA_IMAGE_PATH);
        if (path == null || path.isEmpty()) {
            finish();
            return;
        }

        // 취소하면 화면을 닫고, ViewModel이 정리되며 서버 조회도 멈춘다
        btnBack.setOnClickListener(v -> finish());
        btnCancelAnalysis.setOnClickListener(v -> finish());

        viewModel = new ViewModelProvider(this).get(ScanViewModel.class);
        viewModel.getStatus().observe(this, this::say);
        viewModel.getError().observe(this, message -> {
            if (message == null) {
                return;
            }
            headline.setText(R.string.pill_analyzing_failed);
            btnCancelAnalysis.setText(R.string.pill_analyzing_retake);
            say(message);
        });
        viewModel.getDrugs().observe(this, drugs -> {
            if (drugs == null) {
                return;
            }
            viewModel.consumeDrugs();
            startActivity(OcrResultActivity.newIntent(this, new ArrayList<>(drugs)));
            finish();
        });

        imageFile = new File(path);
        decoder.execute(() -> {
            byte[] jpeg;
            try {
                jpeg = Files.readAllBytes(imageFile.toPath());
            } catch (IOException | RuntimeException e) {
                Log.e(TAG, "사진 불러오기 실패: " + e.getClass().getSimpleName());
                runOnUiThread(() -> {
                    if (!viewModel.isStarted()) {
                        viewModel.failLoad(MSG_LOAD_FAILED);
                    }
                });
                return;
            }
            Bitmap bitmap = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                imgAnalysisTarget.setImageBitmap(bitmap);
                // 화면이 다시 만들어진 경우(회전 등)에는 사진만 다시 보여 주고 분석은 이어서 지켜본다
                if (!viewModel.isStarted()) {
                    viewModel.start(jpeg);
                }
            });
        });
    }

    private void say(String message) {
        description.setText(message);
        tts.speak(message);
    }

    @Override
    protected void onDestroy() {
        if (tts != null) {
            tts.shutdown();
        }
        decoder.shutdownNow();
        // 약봉투에는 환자 정보가 있으므로 화면을 닫을 때 캐시의 사진을 지운다
        if (isFinishing() && imageFile != null) {
            //noinspection ResultOfMethodCallIgnored
            imageFile.delete();
        }
        super.onDestroy();
    }
}
