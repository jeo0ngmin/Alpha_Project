package com.medimate;

import android.os.Bundle;
import android.view.View;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.medimate.auth.AuthRepository;
import com.medimate.auth.SignupValidator;
import com.medimate.tts.TtsManager;
import com.medimate.ui.EdgeToEdgeHelper;
import com.medimate.ui.Notice;

/**
 * 비밀번호 변경 (개인 정보 → 비밀번호 변경, 이메일로 가입한 사용자만).
 * 현재 비밀번호로 본인 확인을 한 뒤 새 비밀번호로 바꾼다. 안내는 화면과 음성으로 함께 한다.
 */
public class ChangePasswordActivity extends AppCompatActivity {

    private static final String MSG_CURRENT_EMPTY = "현재 비밀번호를 입력해 주세요.";
    private static final String MSG_NEW_EMPTY = "새 비밀번호를 입력해 주세요.";
    private static final String MSG_SAME = "현재 비밀번호와 다른 비밀번호를 입력해 주세요.";
    private static final String MSG_CONFIRM_EMPTY = "새 비밀번호를 다시 입력해 주세요.";
    private static final String MSG_MISMATCH = "새 비밀번호가 일치하지 않습니다.";
    private static final String MSG_CHANGING = "비밀번호를 바꾸고 있어요.";
    private static final String MSG_CHANGED = "비밀번호를 바꿨어요.";

    private TextInputLayout tilCurrentPassword;
    private TextInputLayout tilNewPassword;
    private TextInputLayout tilConfirmPassword;

    private TextInputEditText etCurrentPassword;
    private TextInputEditText etNewPassword;
    private TextInputEditText etConfirmPassword;

    private View root;
    private View changeButton;
    private TtsManager tts;
    private final AuthRepository auth = new AuthRepository();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_change_password);

        // 시스템 바·키보드 여백 + 밝은 배경용 상태바 아이콘
        root = findViewById(R.id.change_password_root);
        EdgeToEdgeHelper.padForSystemBars(root);

        tts = new TtsManager(this);

        tilCurrentPassword = findViewById(R.id.til_current_password);
        tilNewPassword = findViewById(R.id.til_new_password);
        tilConfirmPassword = findViewById(R.id.til_confirm_password);

        etCurrentPassword = findViewById(R.id.et_current_password);
        etNewPassword = findViewById(R.id.et_new_password);
        etConfirmPassword = findViewById(R.id.et_confirm_password);

        findViewById(R.id.btn_back).setOnClickListener(v -> finish());

        changeButton = findViewById(R.id.btn_change_password);
        changeButton.setOnClickListener(v -> validateAndChangePassword());
    }

    private void validateAndChangePassword() {
        String currentPassword = getText(etCurrentPassword);
        String newPassword = getText(etNewPassword);
        String confirmPassword = getText(etConfirmPassword);

        tilCurrentPassword.setError(null);
        tilNewPassword.setError(null);
        tilConfirmPassword.setError(null);

        if (currentPassword.isEmpty()) {
            fail(tilCurrentPassword, MSG_CURRENT_EMPTY);
            return;
        }
        if (newPassword.isEmpty()) {
            fail(tilNewPassword, MSG_NEW_EMPTY);
            return;
        }
        if (currentPassword.equals(newPassword)) {
            fail(tilNewPassword, MSG_SAME);
            return;
        }
        // 가입할 때와 같은 비밀번호 규칙 (8자 이상, 영문·숫자 함께)
        String rule = SignupValidator.checkPassword(newPassword);
        if (rule != null) {
            fail(tilNewPassword, rule);
            return;
        }
        if (confirmPassword.isEmpty()) {
            fail(tilConfirmPassword, MSG_CONFIRM_EMPTY);
            return;
        }
        if (!newPassword.equals(confirmPassword)) {
            fail(tilConfirmPassword, MSG_MISMATCH);
            return;
        }

        changeButton.setEnabled(false);
        tts.speak(MSG_CHANGING);
        auth.changePassword(currentPassword, newPassword, new AuthRepository.ResultCallback() {
            @Override
            public void onSuccess() {
                changeButton.setEnabled(true);
                etCurrentPassword.setText("");
                etNewPassword.setText("");
                etConfirmPassword.setText("");
                Notice.say(root, tts, MSG_CHANGED);
            }

            @Override
            public void onError(String message) {
                changeButton.setEnabled(true);
                Notice.say(root, tts, message);
            }
        });
    }

    /** 해당 칸에 오류를 표시하고 읽어 준다 */
    private void fail(TextInputLayout layout, String message) {
        layout.setError(message);
        layout.requestFocus();
        tts.speak(message);
    }

    private String getText(TextInputEditText editText) {
        // 비밀번호는 앞뒤 공백도 글자로 본다 (가입·로그인과 같게)
        return editText.getText() == null ? "" : editText.getText().toString();
    }

    @Override
    protected void onDestroy() {
        tts.shutdown();
        super.onDestroy();
    }
}
