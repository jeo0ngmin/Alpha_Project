package com.medimate.ui;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;

import androidx.appcompat.app.AppCompatActivity;

import com.google.firebase.auth.FirebaseUser;
import com.medimate.HomeActivity;
import com.medimate.R;
import com.medimate.auth.AuthCallback;
import com.medimate.auth.AuthRepository;
import com.medimate.auth.GoogleSignInHelper;
import com.medimate.auth.KakaoSignInHelper;
import com.medimate.auth.SignupValidator;
import com.medimate.tts.TtsManager;

/**
 * 로그인 화면: 간편 로그인(구글 / 카카오 / 전화번호)과 이메일 로그인 (README 7-1).
 * 실패 사유는 화면 아래 안내 띠와 TTS로 함께 알린다.
 */
public class LoginActivity extends AppCompatActivity {

    private static final String TAG = "LoginActivity";
    private static final String EXTRA_MESSAGE = "message";

    private static final String MSG_PASSWORD_EMPTY = "비밀번호를 입력해 주세요.";
    private static final String MSG_SIGNING_IN = "로그인하고 있어요.";
    private static final String MSG_RESET_NEEDS_EMAIL = "이메일 칸에 가입한 이메일을 먼저 입력해 주세요.";
    private static final String MSG_RESET_SENT = "비밀번호 변경 메일을 보냈어요. 메일함을 확인해 주세요.";

    private TtsManager tts;
    private AuthRepository repository;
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
        repository = new AuthRepository();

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

        // 이메일 로그인 (회원가입 화면에서 이메일로 가입한 사용자)
        EditText password = findViewById(R.id.et_login_password);
        findViewById(R.id.btn_email_login).setOnClickListener(v -> signInWithEmail());
        password.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                signInWithEmail();
                return true;
            }
            return false;
        });
        findViewById(R.id.tv_forgot_password).setOnClickListener(v -> sendPasswordReset());
    }

    private void signInWithEmail() {
        String email = text(R.id.et_login_email).trim();
        String password = text(R.id.et_login_password);
        String problem = SignupValidator.checkEmail(email);
        if (problem == null && password.isEmpty()) {
            problem = MSG_PASSWORD_EMPTY;
        }
        if (problem != null) {
            say(problem);
            return;
        }
        View button = findViewById(R.id.btn_email_login);
        button.setEnabled(false);
        tts.speak(MSG_SIGNING_IN);
        repository.signInWithEmail(email, password, new AuthCallback() {
            @Override
            public void onSuccess(FirebaseUser user, boolean isNewUser) {
                ProfileSync.ensure(user, LoginActivity.this::goToMain);
            }

            @Override
            public void onError(String message) {
                button.setEnabled(true);
                say(message);
            }
        });
    }

    /** 비밀번호를 잊었을 때: 이메일 칸에 적은 주소로 변경 메일을 보낸다 */
    private void sendPasswordReset() {
        String email = text(R.id.et_login_email).trim();
        if (SignupValidator.checkEmail(email) != null) {
            say(MSG_RESET_NEEDS_EMAIL);
            findViewById(R.id.et_login_email).requestFocus();
            return;
        }
        repository.sendPasswordReset(email, new AuthRepository.ResultCallback() {
            @Override
            public void onSuccess() {
                say(MSG_RESET_SENT);
            }

            @Override
            public void onError(String message) {
                say(message);
            }
        });
    }

    private String text(int id) {
        EditText input = findViewById(id);
        return input.getText() == null ? "" : input.getText().toString();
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
