package com.medimate.ui;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.View;

import androidx.appcompat.app.AppCompatActivity;

import com.google.firebase.auth.FirebaseUser;
import com.medimate.HomeActivity;
import com.medimate.R;
import com.medimate.auth.AuthCallback;
import com.medimate.auth.AuthRepository;
import com.medimate.auth.GoogleSignInHelper;
import com.medimate.auth.KakaoSignInHelper;
import com.medimate.tts.TtsManager;

/**
 * 로그인 화면: 버튼 세 개 (구글 / 카카오 / 전화번호) (README 7-1).
 * 실패 사유는 화면 아래 안내 띠와 TTS로 함께 알린다.
 */
public class LoginActivity extends AppCompatActivity {

    private static final String TAG = "LoginActivity";
    private static final String EXTRA_MESSAGE = "message";

    private TtsManager tts;
    private View root;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_login);
        root = findViewById(R.id.login_root);
        EdgeToEdgeHelper.padForSystemBars(root);

        // JE 화면의 뒤로가기·회원가입 글자 (원래 JE의 com.medimate.LoginActivity에 있던 것)
        findViewById(R.id.btn_back).setOnClickListener(v -> finish());
        findViewById(R.id.tv_signup).setOnClickListener(v ->
                startActivity(new Intent(this, com.medimate.SignupActivity.class)));

        tts = new TtsManager(this);
        // 탈퇴·재로그인 요청처럼 이전 화면이 남긴 안내를 보여 주고 읽어 준다
        String message = getIntent().getStringExtra(EXTRA_MESSAGE);
        if (message != null && savedInstanceState == null) {
            say(message);
        }
        AuthRepository repository = new AuthRepository();

        findViewById(R.id.btn_phone).setOnClickListener(v ->
                startActivity(new Intent(this, PhoneLoginActivity.class)));

        findViewById(R.id.btn_google).setOnClickListener(v ->
                new GoogleSignInHelper(repository).signIn(this, new AuthCallback() {
                    @Override
                    public void onSuccess(FirebaseUser user, boolean isNewUser) {
                        ProfileSync.ensure(user, LoginActivity.this::goToMain);
                    }

                    @Override
                    public void onError(String message) {
                        say(message);
                    }
                }));

        findViewById(R.id.btn_kakao).setOnClickListener(v ->
                new KakaoSignInHelper().signIn(this, new KakaoSignInHelper.KakaoCallback() {
                    @Override
                    public void onSuccess(long kakaoId, String nickname) {
                        Log.i(TAG, "카카오 로그인 성공");
                        goToMain();
                    }

                    @Override
                    public void onError(String message) {
                        say(message);
                    }
                }));
    }

    private void say(String message) {
        Notice.say(root, tts, message);
    }

    /** @param message 화면이 열리면 읽어 줄 안내. 없으면 null */
    public static Intent newIntent(Context context, String message) {
        Intent intent = new Intent(context, LoginActivity.class);
        return message == null ? intent : intent.putExtra(EXTRA_MESSAGE, message);
    }

    private void goToMain() {
        // 로그인 전 화면(웰컴·로그인)이 뒤로가기로 다시 나오지 않게 한다
        Intent intent = new Intent(this, HomeActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    @Override
    protected void onDestroy() {
        tts.shutdown();
        super.onDestroy();
    }
}
