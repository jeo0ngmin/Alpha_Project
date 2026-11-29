// 음성 안내 (브라우저 TTS). 앱의 TtsManager처럼 새 안내가 오면 이전 안내를 끊는다.
// 화면 읽기 프로그램 사용자를 위해 같은 문장을 aria-live 영역에도 넣는다.

const SPEAK_MAX_CHARS = 300;
const MSG_LONG = "내용이 길어서 앞부분만 읽었어요. 나머지는 화면에서 보거나 약사에게 물어봐 주세요.";

let koreanVoice = null;

function pickVoice() {
  if (!("speechSynthesis" in window)) {
    return;
  }
  const voices = speechSynthesis.getVoices();
  koreanVoice = voices.find((v) => v.lang && v.lang.toLowerCase().startsWith("ko")) || null;
}

if ("speechSynthesis" in window) {
  pickVoice();
  speechSynthesis.addEventListener("voiceschanged", pickVoice);
}

export function speak(text) {
  const announcer = document.getElementById("announcer");
  if (announcer) {
    announcer.textContent = "";
    // 같은 문장을 다시 넣어도 읽히도록 한 박자 뒤에 넣는다
    setTimeout(() => { announcer.textContent = text; }, 50);
  }
  if (!("speechSynthesis" in window) || !text) {
    return;
  }
  speechSynthesis.cancel();
  const utterance = new SpeechSynthesisUtterance(text);
  utterance.lang = "ko-KR";
  utterance.rate = 0.95;
  if (koreanVoice) {
    utterance.voice = koreanVoice;
  }
  speechSynthesis.speak(utterance);
}

export function stopSpeaking() {
  if ("speechSynthesis" in window) {
    speechSynthesis.cancel();
  }
}

/** 아주 긴 글(허가정보 주의사항 등)은 앞부분만 문장·줄 단위로 읽는다 (앱의 spokenPart와 같다) */
export function spokenPart(body) {
  if (body.length <= SPEAK_MAX_CHARS) {
    return body;
  }
  let out = "";
  for (const piece of body.split(/(?<=[.!?])\s+|\n/)) {
    const p = piece.trim();
    if (!p) {
      continue;
    }
    if (out && out.length + p.length > SPEAK_MAX_CHARS) {
      break;
    }
    out += (out ? " " : "") + p;
  }
  if (!out) {
    out = body.slice(0, SPEAK_MAX_CHARS);
  }
  return out + " " + MSG_LONG;
}
