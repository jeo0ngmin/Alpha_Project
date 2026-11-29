package com.medimate.auth;

import android.util.Log;

import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.google.android.gms.tasks.Tasks;

import com.google.firebase.FirebaseNetworkException;
import com.google.firebase.FirebaseTooManyRequestsException;
import com.google.firebase.auth.AuthCredential;
import com.google.firebase.auth.AuthResult;
import com.google.firebase.auth.EmailAuthProvider;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException;
import com.google.firebase.auth.FirebaseAuthInvalidUserException;
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException;
import com.google.firebase.auth.FirebaseAuthUserCollisionException;
import com.google.firebase.auth.FirebaseAuthWeakPasswordException;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.GoogleAuthProvider;
import com.google.firebase.auth.PhoneAuthProvider;
import com.google.firebase.auth.UserInfo;
import com.medimate.data.UserRepository;

import java.util.concurrent.TimeUnit;

/**
 * 로그인 상태의 단일 창구 (README 7-1). 화면은 로그인 방식을 몰라도 되도록 이 클래스만 참조한다.
 * 구글·전화번호 Helper가 만든 Firebase 자격 증명을 받아 로그인한다.
 */
public class AuthRepository {

    private static final String TAG = "AuthRepository";

    static final String MSG_NETWORK = "인터넷 연결을 확인해 주세요.";
    static final String MSG_INVALID = "인증 정보가 올바르지 않아요. 다시 시도해 주세요.";
    static final String MSG_COLLISION = "다른 방법으로 이미 가입된 계정이에요.";
    static final String MSG_FAILED = "로그인에 실패했어요. 다시 시도해 주세요.";
    public static final String MSG_REAUTH = "안전을 위해 다시 로그인한 뒤 탈퇴를 한 번 더 눌러 주세요.";
    static final String MSG_DELETE_FAILED = "탈퇴하지 못했어요. 인터넷 연결을 확인하고 다시 시도해 주세요.";
    static final String MSG_EMAIL_IN_USE = "이미 가입된 이메일이에요. 로그인해 주세요.";
    static final String MSG_WEAK_PASSWORD = "비밀번호가 너무 쉬워요. 다른 비밀번호를 입력해 주세요.";
    static final String MSG_BAD_EMAIL = "이메일 형식이 올바르지 않아요.";
    static final String MSG_SIGNUP_FAILED = "가입하지 못했어요. 다시 시도해 주세요.";
    static final String MSG_RESET_FAILED = "비밀번호 변경 메일을 보내지 못했어요. 다시 시도해 주세요.";
    static final String MSG_LOGIN_WRONG = "이메일이나 비밀번호가 맞지 않아요. 다시 확인해 주세요.";
    static final String MSG_TOO_MANY = "여러 번 틀려서 잠시 막혔어요. 조금 뒤에 다시 시도해 주세요.";
    static final String MSG_CURRENT_PASSWORD_WRONG = "현재 비밀번호가 맞지 않아요.";
    static final String MSG_PASSWORD_CHANGE_FAILED = "비밀번호를 바꾸지 못했어요. 다시 시도해 주세요.";
    static final String MSG_NOT_EMAIL_ACCOUNT = "이메일로 가입한 계정만 비밀번호를 바꿀 수 있어요.";

    /** 결과만 알리는 콜백 (비밀번호 변경 메일 등) */
    public interface ResultCallback {
        /** 메인 스레드에서 불린다 */
        void onSuccess();

        /** 메인 스레드에서 불린다. message는 사용자에게 읽어 줄 문장 */
        void onError(String message);
    }

    /** Firebase는 로그인한 지 오래되면 계정 삭제를 막는다. 그 기준(약 5분)보다 조금 짧게 잡는다 */
    private static final long RECENT_LOGIN_MS = 4 * 60 * 1000L;

    public interface DeleteCallback {
        /** 메인 스레드에서 불린다 */
        void onDeleted();

        /** 메인 스레드에서 불린다. message는 사용자에게 읽어 줄 문장 */
        void onError(String message);
    }

    private final FirebaseAuth auth = FirebaseAuth.getInstance();

    /** 로그인된 사용자. 없으면 null */
    @Nullable
    public FirebaseUser currentUser() {
        return auth.getCurrentUser();
    }

    public boolean isSignedIn() {
        return auth.getCurrentUser() != null;
    }

    public void signInWithCredential(AuthCredential credential, AuthCallback callback) {
        auth.signInWithCredential(credential).addOnCompleteListener(task -> {
            if (!task.isSuccessful() || task.getResult() == null || task.getResult().getUser() == null) {
                Exception e = task.getException();
                Log.e(TAG, "signInWithCredential 실패", e);
                callback.onError(toMessage(e));
                return;
            }
            AuthResult result = task.getResult();
            boolean isNewUser = result.getAdditionalUserInfo() != null
                    && result.getAdditionalUserInfo().isNewUser();
            callback.onSuccess(result.getUser(), isNewUser);
        });
    }

    /**
     * 이메일·비밀번호로 가입한다 (SignupActivity). Firebase 콘솔에서 "이메일/비밀번호" 로그인 방법을 사용 설정해야 한다.
     * 가입되면 바로 로그인 상태가 된다. 이메일·비밀번호는 로그에 남기지 않는다.
     */
    public void signUpWithEmail(String email, String password, AuthCallback callback) {
        auth.createUserWithEmailAndPassword(email.trim(), password).addOnCompleteListener(task -> {
            if (!task.isSuccessful() || task.getResult() == null || task.getResult().getUser() == null) {
                Exception e = task.getException();
                Log.e(TAG, "이메일 가입 실패: " + (e == null ? "unknown" : e.getClass().getSimpleName()));
                callback.onError(signUpMessage(e));
                return;
            }
            callback.onSuccess(task.getResult().getUser(), true);
        });
    }

    /**
     * 이메일·비밀번호로 로그인한다 (회원가입 화면에서 이메일로 가입한 사용자).
     * 이메일·비밀번호는 로그에 남기지 않는다.
     */
    public void signInWithEmail(String email, String password, AuthCallback callback) {
        auth.signInWithEmailAndPassword(email.trim(), password).addOnCompleteListener(task -> {
            if (!task.isSuccessful() || task.getResult() == null || task.getResult().getUser() == null) {
                Exception e = task.getException();
                Log.e(TAG, "이메일 로그인 실패: " + (e == null ? "unknown" : e.getClass().getSimpleName()));
                callback.onError(emailSignInMessage(e));
                return;
            }
            callback.onSuccess(task.getResult().getUser(), false);
        });
    }

    static String emailSignInMessage(@Nullable Exception e) {
        if (e instanceof FirebaseNetworkException) {
            return MSG_NETWORK;
        }
        if (e instanceof FirebaseTooManyRequestsException) {
            return MSG_TOO_MANY;
        }
        // 없는 계정인지 비밀번호가 틀렸는지는 구분해서 알려 주지 않는다 (계정이 있는지 알아내는 데 쓰일 수 있다)
        if (e instanceof FirebaseAuthInvalidCredentialsException || e instanceof FirebaseAuthInvalidUserException) {
            return MSG_LOGIN_WRONG;
        }
        return MSG_FAILED;
    }

    /**
     * 비밀번호 변경 (이메일로 가입한 사용자만). 현재 비밀번호로 본인 확인을 한 뒤 새 비밀번호로 바꾼다.
     * 비밀번호는 로그에 남기지 않는다.
     */
    public void changePassword(String currentPassword, String newPassword, ResultCallback callback) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null || user.getEmail() == null
                || !UserRepository.PROVIDER_EMAIL.equals(providerOf(user))) {
            callback.onError(MSG_NOT_EMAIL_ACCOUNT);
            return;
        }
        AuthCredential credential = EmailAuthProvider.getCredential(user.getEmail(), currentPassword);
        user.reauthenticate(credential).addOnCompleteListener(reauth -> {
            if (!reauth.isSuccessful()) {
                Exception e = reauth.getException();
                Log.e(TAG, "비밀번호 변경 본인 확인 실패: " + (e == null ? "unknown" : e.getClass().getSimpleName()));
                callback.onError(passwordChangeMessage(e, true));
                return;
            }
            user.updatePassword(newPassword).addOnCompleteListener(update -> {
                if (update.isSuccessful()) {
                    callback.onSuccess();
                    return;
                }
                Exception e = update.getException();
                Log.e(TAG, "비밀번호 변경 실패: " + (e == null ? "unknown" : e.getClass().getSimpleName()));
                callback.onError(passwordChangeMessage(e, false));
            });
        });
    }

    /** @param reauth 현재 비밀번호 확인 단계에서 난 오류인지 */
    static String passwordChangeMessage(@Nullable Exception e, boolean reauth) {
        if (e instanceof FirebaseNetworkException) {
            return MSG_NETWORK;
        }
        if (e instanceof FirebaseTooManyRequestsException) {
            return MSG_TOO_MANY;
        }
        if (e instanceof FirebaseAuthWeakPasswordException) {
            return MSG_WEAK_PASSWORD;
        }
        if (reauth && e instanceof FirebaseAuthInvalidCredentialsException) {
            return MSG_CURRENT_PASSWORD_WRONG;
        }
        return MSG_PASSWORD_CHANGE_FAILED;
    }

    /** 비밀번호 변경 메일을 보낸다 (이메일로 가입한 사용자만). */
    public void sendPasswordReset(String email, ResultCallback callback) {
        auth.sendPasswordResetEmail(email).addOnCompleteListener(task -> {
            if (task.isSuccessful()) {
                callback.onSuccess();
            } else {
                Exception e = task.getException();
                Log.e(TAG, "비밀번호 변경 메일 실패: " + (e == null ? "unknown" : e.getClass().getSimpleName()));
                callback.onError(e instanceof FirebaseNetworkException ? MSG_NETWORK : MSG_RESET_FAILED);
            }
        });
    }

    static String signUpMessage(@Nullable Exception e) {
        if (e instanceof FirebaseNetworkException) {
            return MSG_NETWORK;
        }
        if (e instanceof FirebaseAuthUserCollisionException) {
            return MSG_EMAIL_IN_USE;
        }
        if (e instanceof FirebaseAuthWeakPasswordException) {
            return MSG_WEAK_PASSWORD;
        }
        if (e instanceof FirebaseAuthInvalidCredentialsException) {
            return MSG_BAD_EMAIL;
        }
        return MSG_SIGNUP_FAILED;
    }

    /** 서버 요청에 붙일 Firebase ID 토큰 (backend/README.md "영양제 챗봇 Claude 중계"). 로그인 안 했으면 null. 메인 스레드에서 부르지 않는다 */
    @Nullable
    @WorkerThread
    public String idTokenBlocking() throws Exception {
        return idTokenBlocking(false);
    }

    /** forceRefresh: 서버가 401(만료)로 답했을 때 새 토큰을 받는다. 백그라운드 스레드에서만 부른다 */
    public String idTokenBlocking(boolean forceRefresh) throws Exception {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            return null;
        }
        return Tasks.await(user.getIdToken(forceRefresh), 20, TimeUnit.SECONDS).getToken();
    }

    /** 로그인 방식 (UserRepository.PROVIDER_*). 구글·전화번호가 아니면 "unknown" */
    public static String providerOf(FirebaseUser user) {
        for (UserInfo info : user.getProviderData()) {
            if (GoogleAuthProvider.PROVIDER_ID.equals(info.getProviderId())) {
                return UserRepository.PROVIDER_GOOGLE;
            }
            if (PhoneAuthProvider.PROVIDER_ID.equals(info.getProviderId())) {
                return UserRepository.PROVIDER_PHONE;
            }
            if (EmailAuthProvider.PROVIDER_ID.equals(info.getProviderId())) {
                return UserRepository.PROVIDER_EMAIL;
            }
        }
        return "unknown";
    }

    /** 계정 삭제가 가능할 만큼 최근에 로그인했는지. 아니면 데이터를 지우기 전에 다시 로그인하게 한다 */
    public boolean hasRecentLogin() {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null || user.getMetadata() == null) {
            return false;
        }
        return System.currentTimeMillis() - user.getMetadata().getLastSignInTimestamp() < RECENT_LOGIN_MS;
    }

    /**
     * 탈퇴: Firebase 계정 삭제 (README 7-6). 데이터는 먼저 UserRepository.deleteAllData로 지운다.
     * 삭제되면 로그아웃 상태가 되어 기기 안 복약 데이터·알림은 MedicationRepository가 지운다 (README 9-6).
     */
    public void deleteAccount(DeleteCallback callback) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            callback.onError(MSG_DELETE_FAILED);
            return;
        }
        user.delete().addOnCompleteListener(task -> {
            if (task.isSuccessful()) {
                new KakaoSignInHelper().signOut();
                callback.onDeleted();
                return;
            }
            Exception e = task.getException();
            Log.e(TAG, "계정 삭제 실패: " + (e == null ? "unknown" : e.getClass().getSimpleName()));
            if (e instanceof FirebaseAuthRecentLoginRequiredException) {
                signOut();
                callback.onError(MSG_REAUTH);
            } else {
                callback.onError(e instanceof FirebaseNetworkException ? MSG_NETWORK : MSG_DELETE_FAILED);
            }
        });
    }

    /** 로그아웃: Firebase + 카카오 (README 7-6). 카카오로 로그인하지 않았으면 카카오 쪽은 실패 로그만 남는다. */
    public void signOut() {
        auth.signOut();
        new KakaoSignInHelper().signOut();
    }

    static String toMessage(@Nullable Exception e) {
        if (e instanceof FirebaseNetworkException) {
            return MSG_NETWORK;
        }
        if (e instanceof FirebaseAuthInvalidCredentialsException) {
            return MSG_INVALID;
        }
        if (e instanceof FirebaseAuthUserCollisionException) {
            return MSG_COLLISION;
        }
        return MSG_FAILED;
    }
}
