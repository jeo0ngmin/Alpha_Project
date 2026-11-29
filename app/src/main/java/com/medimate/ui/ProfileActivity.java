package com.medimate.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.google.firebase.auth.FirebaseUser;
import com.medimate.ChangePasswordActivity;
import com.medimate.R;
import com.medimate.auth.AuthRepository;
import com.medimate.auth.KakaoSignInHelper;
import com.medimate.auth.PhoneAuthHelper;
import com.medimate.data.UserRepository;
import com.medimate.tts.TtsManager;

/** 내 정보 (JE 화면, README 10-2 B5): 로그인 방식·이메일·전화번호 표시, 비밀번호 변경, 로그아웃, 탈퇴. */
public class ProfileActivity extends AppCompatActivity {

    private static final String MSG_NO_PASSWORD = "구글, 전화번호, 카카오로 로그인하면 비밀번호가 없어서 바꿀 비밀번호가 없어요.";

    private TtsManager tts;
    private View root;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_profile);
        root = findViewById(R.id.profile_root);
        EdgeToEdgeHelper.padForSystemBars(root);

        tts = new TtsManager(this);
        AuthRepository auth = new AuthRepository();
        FirebaseUser user = auth.currentUser();

        findViewById(R.id.btn_back).setOnClickListener(v -> finish());

        // JE 화면의 "아이디 표시" 칸에 로그인 방식을 보여 준다. 누르면 읽어 준다
        bindInfo(R.id.btn_id, getString(R.string.profile_login_method, methodLabel(user)));

        // 이메일·전화번호 칸: 실제 값을 보여 주고, 누르면 읽어 준다
        String email = user == null ? null : user.getEmail();
        String phone = user == null ? null : PhoneAuthHelper.toDisplay(user.getPhoneNumber());
        bindInfo(R.id.btn_email, getString(R.string.profile_email, orNone(email)));
        bindInfo(R.id.btn_phone, getString(R.string.profile_phone, orNone(phone)));

        // 비밀번호 변경: 이메일로 가입한 사용자만 비밀번호가 있다
        findViewById(R.id.btn_password).setOnClickListener(v -> changePassword(user));

        findViewById(R.id.btn_logout).setOnClickListener(v -> signOut(auth));

        findViewById(R.id.btn_withdraw).setOnClickListener(v ->
                startActivity(new Intent(this, com.medimate.WithdrawActivity.class)));
    }

    private void bindInfo(int id, String text) {
        TextView view = findViewById(id);
        view.setText(text);
        view.setOnClickListener(v -> tts.speak(text));
    }

    private String orNone(String value) {
        return value == null || value.isEmpty() ? getString(R.string.profile_none) : value;
    }

    private void changePassword(FirebaseUser user) {
        if (user == null || !UserRepository.PROVIDER_EMAIL.equals(AuthRepository.providerOf(user))
                || user.getEmail() == null) {
            // 음성만 내면 눌러도 아무 일이 없는 것처럼 보여서 화면에도 띄운다
            Notice.say(root, tts, MSG_NO_PASSWORD);
            return;
        }
        startActivity(new Intent(this, ChangePasswordActivity.class));
    }

    private void signOut(AuthRepository auth) {
        // Firebase 로그아웃 → 복약 데이터·알림 정리는 MedicationRepository가 계정 변경을 보고 처리한다 (README 9-6)
        auth.signOut();
        Intent intent = new Intent(this, LoginActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private String methodLabel(FirebaseUser user) {
        if (user == null) {
            // Firebase 사용자가 아니면 카카오 로그인이다 (README 7-5). 카카오 토큰도 없으면 로그인하지 않은 것
            return getString(new KakaoSignInHelper().hasToken()
                    ? R.string.profile_method_kakao : R.string.profile_method_none);
        }
        switch (AuthRepository.providerOf(user)) {
            case UserRepository.PROVIDER_GOOGLE:
                return getString(R.string.profile_method_google);
            case UserRepository.PROVIDER_PHONE:
                return getString(R.string.profile_method_phone);
            case UserRepository.PROVIDER_EMAIL:
                return getString(R.string.profile_method_email);
            default:
                return getString(R.string.profile_method_unknown);
        }
    }

    @Override
    protected void onDestroy() {
        tts.shutdown();
        super.onDestroy();
    }
}
