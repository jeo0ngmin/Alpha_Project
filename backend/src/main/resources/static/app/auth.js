// 로그인 (Firebase 웹). 설정값은 서버의 /web/config에서 받는다 (소스에 키를 두지 않는다).
// 서버가 Firebase 설정을 주지 않으면 로그인 없이 쓴다 (서버 로그인 확인이 꺼진 시험 환경).

const FIREBASE_VERSION = "10.12.2";
const BASE = `https://www.gstatic.com/firebasejs/${FIREBASE_VERSION}`;

let auth = null;
let sdk = null;
let firebaseApp = null;

/** 같은 Firebase 앱을 복용 기록(doses.js)에서도 쓴다. 로그인을 안 쓰면 null */
export function getFirebaseApp() {
  return firebaseApp;
}

export { FIREBASE_VERSION };

/** 로그인 기능을 켠다. 돌려주는 값: 로그인을 써야 하면 true */
export async function initAuth() {
  let config = null;
  try {
    const response = await fetch("/web/config");
    config = (await response.json()).firebase;
  } catch (e) {
    config = null;
  }
  if (!config) {
    return false;
  }
  const appModule = await import(`${BASE}/firebase-app.js`);
  sdk = await import(`${BASE}/firebase-auth.js`);
  firebaseApp = appModule.initializeApp(config);
  auth = sdk.getAuth(firebaseApp);
  auth.languageCode = "ko";
  // 처음 로그인 상태를 읽을 때까지 기다린다
  await new Promise((resolve) => {
    const stop = sdk.onAuthStateChanged(auth, () => {
      stop();
      resolve();
    });
  });
  return true;
}

export function currentUser() {
  return auth ? auth.currentUser : null;
}

/** 서버 요청에 붙일 토큰. 로그인하지 않았으면 null */
export async function idToken(forceRefresh = false) {
  const user = currentUser();
  if (!user) {
    return null;
  }
  try {
    return await user.getIdToken(forceRefresh);
  } catch (e) {
    return null;
  }
}

export async function signInWithEmail(email, password) {
  await sdk.signInWithEmailAndPassword(auth, email, password);
}

export async function signInWithGoogle() {
  await sdk.signInWithPopup(auth, new sdk.GoogleAuthProvider());
}

// ── 전화번호 로그인 (앱의 PhoneAuthHelper와 같은 Firebase 전화번호 인증) ──
let recaptcha = null;
let confirmation = null;

/** 국내 번호를 국제 형식으로 바꾼다. "010-1234-5678" → "+821012345678". 형식이 아니면 null */
export function toE164(phone) {
  let digits = String(phone || "").replace(/[^0-9+]/g, "");
  if (digits.startsWith("+82")) {
    digits = "0" + digits.slice(3);
  }
  if (!/^01[016789]\d{7,8}$/.test(digits)) {
    return null;
  }
  return "+82" + digits.slice(1);
}

/** 화면을 다시 그려도 사라지지 않게 자동 입력 방지(reCAPTCHA) 자리를 body에 하나 둔다 */
function recaptchaVerifier() {
  if (!recaptcha) {
    let box = document.getElementById("recaptcha-box");
    if (!box) {
      box = document.createElement("div");
      box.id = "recaptcha-box";
      document.body.append(box);
    }
    recaptcha = new sdk.RecaptchaVerifier(auth, box, { size: "invisible" });
  }
  return recaptcha;
}

/** 인증번호 문자를 보낸다 */
export async function sendPhoneCode(phone) {
  const e164 = toE164(phone);
  if (!e164) {
    throw { code: "auth/invalid-phone-number" };
  }
  try {
    confirmation = await sdk.signInWithPhoneNumber(auth, e164, recaptchaVerifier());
  } catch (e) {
    // 실패하면 자동 입력 방지 확인을 새로 받아야 다시 보낼 수 있다
    if (recaptcha) {
      recaptcha.clear();
      recaptcha = null;
    }
    throw e;
  }
}

/** 문자로 받은 인증번호로 로그인한다 */
export async function confirmPhoneCode(code) {
  if (!confirmation) {
    throw { code: "auth/missing-verification-id" };
  }
  await confirmation.confirm(String(code).replace(/\D/g, ""));
  confirmation = null;
}

export async function signOut() {
  if (auth) {
    await sdk.signOut(auth);
  }
}

/** Firebase 오류를 읽어 줄 문장으로 바꾼다 */
export function loginErrorMessage(error) {
  const code = error && error.code ? error.code : "";
  if (code.includes("invalid-credential") || code.includes("wrong-password") || code.includes("user-not-found")) {
    return "이메일 또는 비밀번호가 맞지 않아요.";
  }
  if (code.includes("invalid-phone-number")) {
    return "휴대폰 번호를 확인해 주세요. 예: 010-1234-5678";
  }
  if (code.includes("invalid-verification-code")) {
    return "인증번호가 맞지 않아요. 문자로 받은 6자리를 다시 입력해 주세요.";
  }
  if (code.includes("code-expired") || code.includes("missing-verification-id")) {
    return "인증번호 시간이 지났어요. 인증번호를 다시 받아 주세요.";
  }
  if (code.includes("quota-exceeded")) {
    return "오늘 보낼 수 있는 인증 문자를 다 썼어요. 이메일이나 구글로 로그인해 주세요.";
  }
  if (code.includes("captcha")) {
    return "자동 입력 방지 확인을 통과하지 못했어요. 다시 시도해 주세요.";
  }
  if (code.includes("operation-not-allowed")) {
    return "전화번호 로그인이 꺼져 있어요. Firebase에서 전화 로그인을 켜 주세요.";
  }
  if (code.includes("too-many-requests")) {
    return "로그인 시도가 너무 많아요. 잠시 후 다시 시도해 주세요.";
  }
  if (code.includes("popup-closed")) {
    return "구글 로그인 창이 닫혔어요. 다시 시도해 주세요.";
  }
  if (code.includes("unauthorized-domain")) {
    return "이 주소에서는 로그인을 쓸 수 없어요. Firebase 승인된 도메인에 주소를 추가해 주세요.";
  }
  if (code.includes("network")) {
    return "인터넷 연결을 확인하고 다시 시도해 주세요.";
  }
  return "로그인하지 못했어요. 다시 시도해 주세요.";
}
