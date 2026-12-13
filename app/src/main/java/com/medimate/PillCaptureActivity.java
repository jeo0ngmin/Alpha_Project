package com.medimate;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;
import com.medimate.net.LocalNetworkPermission;
import com.medimate.tts.TtsManager;
import com.medimate.ui.EdgeToEdgeHelper;
import com.medimate.ui.LargeText;
import com.medimate.ui.camera.GuideOverlayView;
import com.medimate.ui.camera.GuidedCameraActivity;


public class PillCaptureActivity extends AppCompatActivity {

    private static final String STATE_SELECTED_URI = "state_selected_uri";

    private ImageView imgPillPreview;
    private LinearLayout layoutEmptyPreview;
    private MaterialButton btnStartAnalysis;

    private TtsManager tts;
    private Uri selectedImageUri;

    /*
     * 앱 안 촬영 화면(가이드 틀)에서 찍은 사진을 받는 코드. 권한 요청과 촬영 요령 안내는 그 화면이 한다
     */
    private final ActivityResultLauncher<Integer> cameraLauncher =
            registerForActivityResult(
                    new GuidedCameraActivity.Contract(),
                    uri -> {
                        if (uri != null) {
                            showSelectedImage(uri);
                            say(getString(R.string.pill_photo_ready));
                        }
                    }
            );

    /*
     * 갤러리 선택 결과를 받는 코드
     */
    private final ActivityResultLauncher<String> galleryLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.GetContent(),
                    uri -> {
                        if (uri != null) {
                            showSelectedImage(uri);
                            say(getString(R.string.pill_photo_ready));
                        }
                    }
            );

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_pill_capture);
        EdgeToEdgeHelper.padForSystemBars(findViewById(R.id.pill_capture_root));
        // 글씨를 크게 해 둔 기기에서는 카메라·갤러리 버튼을 세로로 쌓는다 (글자가 잘리지 않게)
        LargeText.stackIfLarge(findViewById(R.id.row_photo_buttons));
        // 같은 와이파이의 서버(PC)에 연결할 때 필요한 로컬 네트워크 권한을 묻는다
        LocalNetworkPermission.requestIfNeeded(this);
        tts = new TtsManager(this);

        ImageButton btnBack = findViewById(R.id.btn_back);
        MaterialButton btnCamera = findViewById(R.id.btn_camera);
        MaterialButton btnGallery = findViewById(R.id.btn_gallery);

        imgPillPreview = findViewById(R.id.img_pill_preview);
        layoutEmptyPreview = findViewById(R.id.layout_empty_preview);
        btnStartAnalysis = findViewById(R.id.btn_start_analysis);

        /*
         * 화면 회전 등으로 Activity가 다시 만들어졌을 때
         * 선택했던 이미지 주소 복원
         */
        if (savedInstanceState != null) {
            String selectedUriText =
                    savedInstanceState.getString(STATE_SELECTED_URI);

            if (selectedUriText != null) {
                showSelectedImage(Uri.parse(selectedUriText));
            }
        }

        // 뒤로가기
        btnBack.setOnClickListener(v -> finish());

        // 앱 안 카메라 실행. 촬영 화면이 가이드 틀을 보여 주고 촬영 요령을 읽어 준다
        btnCamera.setOnClickListener(v -> cameraLauncher.launch(GuideOverlayView.MODE_PILL));

        // 갤러리 실행
        btnGallery.setOnClickListener(v ->
                galleryLauncher.launch("image/*")
        );

        // 분석 화면으로 이동
        btnStartAnalysis.setOnClickListener(v -> {
            if (selectedImageUri == null) {
                say(getString(R.string.select_image_first));

                return;
            }

            Intent intent = new Intent(
                    PillCaptureActivity.this,
                    PillAnalyzingActivity.class
            );

            intent.putExtra(
                    PillAnalyzingActivity.EXTRA_IMAGE_URI,
                    selectedImageUri.toString()
            );

            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

            startActivity(intent);
        });
    }

    /*
     * 카메라 또는 갤러리에서 선택한 사진을 미리보기에 표시
     */
    private void showSelectedImage(Uri imageUri) {
        selectedImageUri = imageUri;

        imgPillPreview.setImageDrawable(null);
        imgPillPreview.setImageURI(imageUri);

        imgPillPreview.setVisibility(View.VISIBLE);
        layoutEmptyPreview.setVisibility(View.GONE);

        btnStartAnalysis.setEnabled(true);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);

        if (selectedImageUri != null) {
            outState.putString(
                    STATE_SELECTED_URI,
                    selectedImageUri.toString()
            );
        }

    }

    /** 안내는 짧게 보여 주고 읽어 준다 */
    private void say(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
        tts.speak(message);
    }

    @Override
    protected void onDestroy() {
        tts.shutdown();
        super.onDestroy();
    }
}
