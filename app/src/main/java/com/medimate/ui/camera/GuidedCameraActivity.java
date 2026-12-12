package com.medimate.ui.camera;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.Surface;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContract;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageCapture;
import androidx.camera.core.ImageCaptureException;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;

import com.google.android.material.button.MaterialButton;
import com.google.common.util.concurrent.ListenableFuture;
import com.medimate.R;
import com.medimate.tts.TtsManager;
import com.medimate.ui.EdgeToEdgeHelper;

import java.io.File;
import java.io.IOException;

/**
 * 앱 안 촬영 화면. 카메라 미리보기 위에 가이드 틀(알약: 가운데 정사각형, 약봉투: 큰 직사각형)을 겹쳐 보여 주고,
 * 화면을 열면 촬영 요령을 읽어 준다. 찍은 사진은 앱 캐시(images/)에 저장해 FileProvider 주소로 돌려준다.
 * 사진은 자르지 않는다 (서버가 알약·봉투를 찾는다).
 */
public class GuidedCameraActivity extends AppCompatActivity {

    private static final String TAG = "GuidedCameraActivity";
    private static final String EXTRA_MODE = "mode";

    private TtsManager tts;
    private ImageCapture imageCapture;
    private MaterialButton shutter;
    private int mode;

    private final ActivityResultLauncher<String> requestCamera =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) {
                    startCamera();
                } else {
                    tts.speak(getString(R.string.camera_permission_denied));
                    finish();
                }
            });

    /** 촬영 화면을 열고 찍은 사진 주소를 받는다. 취소하면 null */
    public static class Contract extends ActivityResultContract<Integer, Uri> {
        @NonNull
        @Override
        public Intent createIntent(@NonNull Context context, Integer mode) {
            return new Intent(context, GuidedCameraActivity.class).putExtra(EXTRA_MODE, mode);
        }

        @Override
        public Uri parseResult(int resultCode, @Nullable Intent intent) {
            return resultCode == Activity.RESULT_OK && intent != null ? intent.getData() : null;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_guided_camera);
        EdgeToEdgeHelper.padForSystemBars(findViewById(R.id.guided_camera_root));
        tts = new TtsManager(this);

        mode = getIntent().getIntExtra(EXTRA_MODE, GuideOverlayView.MODE_PILL);
        boolean bag = mode == GuideOverlayView.MODE_BAG;
        GuideOverlayView overlay = findViewById(R.id.guide_overlay);
        overlay.setMode(mode);
        TextView guide = findViewById(R.id.tv_guide);
        guide.setText(bag ? R.string.camera_guide_bag : R.string.camera_guide_pill);

        shutter = findViewById(R.id.btn_shutter);
        shutter.setEnabled(false);
        shutter.setOnClickListener(v -> takePhoto());
        findViewById(R.id.btn_back).setOnClickListener(v -> finish());

        if (savedInstanceState == null) {
            tts.speak(getString(bag ? R.string.camera_voice_bag : R.string.camera_voice_pill));
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera();
        } else {
            requestCamera.launch(Manifest.permission.CAMERA);
        }
    }

    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(this);
        future.addListener(() -> {
            try {
                ProcessCameraProvider provider = future.get();
                PreviewView view = findViewById(R.id.camera_preview);
                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(view.getSurfaceProvider());
                imageCapture = new ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                        .setTargetRotation(view.getDisplay() != null ? view.getDisplay().getRotation() : Surface.ROTATION_0)
                        .build();
                provider.unbindAll();
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, imageCapture);
                shutter.setEnabled(true);
            } catch (Exception e) {
                Log.e(TAG, "카메라 시작 실패", e);
                tts.speak(getString(R.string.camera_start_failed));
                finish();
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void takePhoto() {
        if (imageCapture == null) {
            return;
        }
        File file;
        try {
            File dir = new File(getCacheDir(), "images");
            if (!dir.exists() && !dir.mkdirs()) {
                throw new IOException("폴더를 만들 수 없음");
            }
            file = File.createTempFile(mode == GuideOverlayView.MODE_BAG ? "bag_" : "pill_", ".jpg", dir);
        } catch (IOException e) {
            tts.speak(getString(R.string.camera_file_error));
            return;
        }
        shutter.setEnabled(false);
        tts.speak(getString(R.string.camera_taking));
        ImageCapture.OutputFileOptions options = new ImageCapture.OutputFileOptions.Builder(file).build();
        imageCapture.takePicture(options, ContextCompat.getMainExecutor(this), new ImageCapture.OnImageSavedCallback() {
            @Override
            public void onImageSaved(@NonNull ImageCapture.OutputFileResults results) {
                Uri uri = FileProvider.getUriForFile(GuidedCameraActivity.this,
                        getPackageName() + ".fileprovider", file);
                setResult(RESULT_OK, new Intent().setData(uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                finish();
            }

            @Override
            public void onError(@NonNull ImageCaptureException e) {
                Log.e(TAG, "촬영 실패", e);
                shutter.setEnabled(true);
                tts.speak(getString(R.string.camera_take_failed));
            }
        });
    }

    @Override
    protected void onDestroy() {
        tts.shutdown();
        super.onDestroy();
    }
}
