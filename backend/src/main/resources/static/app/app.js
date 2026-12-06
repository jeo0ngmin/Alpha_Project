// Medimate 시연용 웹앱. 앱(JE 화면)의 흐름을 그대로 따른다:
// 홈 → 알약/약봉투 촬영 → 분석 중 → 결과 목록 → 약 상세(카드를 누르면 보여 주고 읽어 준다).
// 약 설명·주의사항은 서버가 준 공공데이터(e약은요·허가정보)만 쓰고, 이 웹앱이 만들어 내지 않는다.
import * as api from "./api.js";
import {
  confirmPhoneCode, currentUser, initAuth, loginErrorMessage, sendPhoneCode, signInWithGoogle, signOut,
} from "./auth.js";
import {
  addSchedule, cancelTaken, EVERY_DAY, intakeDecision, isoDate, loadToday, markTaken, newSlot, periodOf, timeText,
  validateDraft,
} from "./doses.js";
import { toUploadJpeg } from "./image.js";
import { speak, spokenPart, stopSpeaking } from "./speech.js";

const NO_OFFICIAL_INFO = "공식 정보를 찾지 못했어요";
const MSG_EMPTY = "봉투와 공식 자료에서 찾지 못했어요. 약사에게 확인해 주세요.";
const MAX_CANDIDATES = 3;

const screen = document.getElementById("screen");
const dialogRoot = document.getElementById("dialog-root");

/** 분석 결과. 새 분석을 하면 바뀐다 */
const state = {
  drugs: [],          // 화면용 약 목록 (toDrug 결과)
  notes: null,        // 알약 후보일 때 항목별 한 줄 (업체명)
  candidates: false,  // 알약 후보 목록인지
  summary: "",        // 결과 화면에 들어올 때 읽을 문장
  photoUrl: null,     // 분석 중 화면에 보일 사진
  controller: null,   // 분석 취소용
  reminderPrefill: null, // 약 상세에서 "복용 알림 만들기"로 넘긴 약 이름
  announce: null,     // 다음 화면을 그린 뒤 읽을 문장
};

let loginRequired = false;

// ── 작은 도우미 ─────────────────────────────────────────────

/** 요소 만들기. 서버 글자는 textContent로만 넣는다 (HTML로 해석하지 않는다) */
function h(tag, attrs = {}, ...children) {
  const el = document.createElement(tag);
  for (const [key, value] of Object.entries(attrs)) {
    if (value === null || value === undefined || value === false) {
      continue;
    }
    if (key === "class") {
      el.className = value;
    } else if (key.startsWith("on")) {
      el.addEventListener(key.slice(2), value);
    } else if (key === "html") {
      el.innerHTML = value; // 아이콘 SVG(이 파일의 상수)에만 쓴다
    } else {
      el.setAttribute(key, value === true ? "" : value);
    }
  }
  for (const child of children.flat()) {
    if (child === null || child === undefined || child === false) {
      continue;
    }
    el.append(child instanceof Node ? child : document.createTextNode(String(child)));
  }
  return el;
}

const ICON = {
  back: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M15 18l-6-6 6-6"/></svg>',
  chevron: '<svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M9 6l6 6-6 6"/></svg>',
  camera: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M4 8h3l2-3h6l2 3h3v11H4z"/><circle cx="12" cy="13" r="3.5"/></svg>',
  gallery: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect x="3" y="4" width="18" height="16" rx="3"/><circle cx="9" cy="10" r="1.8"/><path d="M21 16l-5-5-9 9"/></svg>',
  pill: '<svg viewBox="0 0 24 24" fill="none" aria-hidden="true"><g transform="rotate(-40 12 12)"><rect x="3" y="8" width="18" height="8" rx="4" fill="#C9CDD3"/><path d="M12 8h5a4 4 0 010 8h-5z" fill="#6E8979"/></g></svg>',
  bag: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M5 7h14l-1 13H6z"/><path d="M9 7V5a3 3 0 016 0v2"/><path d="M12 11v5M9.5 13.5h5"/></svg>',
  logout: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M15 4h3a2 2 0 012 2v12a2 2 0 01-2 2h-3"/><path d="M10 17l5-5-5-5M15 12H4"/></svg>',
};

function icon(name, cls = "") {
  return h("span", { class: cls, html: ICON[name] });
}

function render(...nodes) {
  stopSpeaking();
  closeDialog();
  screen.replaceChildren(...nodes);
  screen.focus({ preventScroll: true });
  window.scrollTo(0, 0);
}

function header(title, { back = true } = {}) {
  return h("div", { class: "header" },
    back ? h("button", { class: "icon-btn", "aria-label": "뒤로 가기", onclick: () => history.back(), html: ICON.back }) : null,
    h("h1", {}, title));
}

function go(path) {
  location.hash = path;
}

// ── 화면: 로그인 ─────────────────────────────────────────────

function loginScreen() {
  const error = h("p", { class: "error", role: "alert" });
  const fail = (e) => {
    const message = loginErrorMessage(e);
    error.textContent = message;
    speak(message);
  };
  const loggedIn = () => {
    go("/home");
    route();
  };

  // 전화번호 로그인: 번호 입력 → 인증번호 받기 → 6자리 입력 → 확인
  const phone = h("input", { type: "tel", id: "phone", inputmode: "numeric", autocomplete: "tel", placeholder: "010-1234-5678", required: true });
  const code = h("input", { type: "text", id: "code", inputmode: "numeric", autocomplete: "one-time-code", maxlength: "6", required: true });
  const sendButton = h("button", { class: "btn primary", type: "submit" }, "인증번호 받기");
  const codeStep = h("div", { hidden: true },
    h("label", { for: "code" }, "인증번호 6자리"), code,
    h("button", {
      class: "btn primary", type: "button",
      onclick: async () => {
        error.textContent = "";
        try {
          await confirmPhoneCode(code.value);
          loggedIn();
        } catch (e) {
          fail(e);
        }
      },
    }, "확인"));
  const phoneForm = h("form", {
    onsubmit: async (event) => {
      event.preventDefault();
      error.textContent = "";
      sendButton.disabled = true;
      try {
        await sendPhoneCode(phone.value);
        codeStep.hidden = false;
        sendButton.textContent = "인증번호 다시 받기";
        sendButton.className = "btn";
        code.focus();
        speak("인증번호를 문자로 보냈어요. 6자리를 입력하고 확인을 눌러 주세요.");
      } catch (e) {
        fail(e);
      } finally {
        sendButton.disabled = false;
      }
    },
  },
  h("label", { for: "phone" }, "휴대폰 번호"), phone,
  sendButton);

  render(h("div", { class: "login" },
    h("img", { src: "logo.png", alt: "" }),
    h("h1", {}, "Medimate"),
    h("p", { class: "sub" }, "똑똑한 복약 관리"),
    phoneForm,
    codeStep,
    error,
    h("p", { class: "divider" }, h("span", {}, "또는")),
    h("button", {
      class: "btn", type: "button",
      onclick: async () => {
        error.textContent = "";
        try {
          await signInWithGoogle();
          loggedIn();
        } catch (e) {
          fail(e);
        }
      },
    }, "Google로 로그인하기"),
    h("p", { class: "foot" }, "시연용 웹 버전입니다. 처음 로그인하면 계정이 새로 만들어져요.")));
  speak("메디메이트입니다. 로그인해 주세요.");
}

// ── 화면: 홈 ────────────────────────────────────────────────

function homeScreen() {
  render(
    h("div", { class: "brand" },
      h("img", { src: "logo.png", alt: "" }),
      h("span", {}, "Medimate"),
      loginRequired ? h("button", {
        class: "icon-btn", "aria-label": "로그아웃", html: ICON.logout,
        onclick: async () => {
          await signOut();
          route();
        },
      }) : null),
    h("h2", { class: "greeting" }, "좋은 하루예요!"),
    h("p", { class: "sub" }, "사진을 찍으면 어떤 약인지 알려 드리고 읽어 드려요."),
    loginRequired ? todayCard() : null,
    h("h2", { class: "section-title" }, "빠른 기능"),
    h("div", { class: "quick" },
      h("button", { class: "card-btn soft", onclick: () => go("/bag") },
        h("span", { class: "circle" }, icon("bag")),
        h("span", {}, h("span", { class: "title" }, "약 봉투 분석"), h("span", { class: "desc" }, "처방 내용을 확인해요."))),
      h("button", { class: "card-btn soft", onclick: () => go("/pill") },
        h("span", { class: "circle" }, icon("pill")),
        h("span", {}, h("span", { class: "title" }, "알약 분석"), h("span", { class: "desc" }, "알약 정보를 알아봐요.")))),
    h("p", { class: "foot" }, "시연용 웹 버전 · 알림 소리는 안드로이드 앱에서 울려요."));
  if (state.announce) {
    speak(state.announce);
    state.announce = null;
  }
}

// ── 홈: 오늘의 복약 (앱 홈과 같은 기록을 함께 본다) ─────────────

function todayCard() {
  const count = h("span", { class: "count" }, "");
  const bar = h("span", { class: "bar-fill", style: "width:0%" });
  const list = h("div", { class: "dose-list" }, h("p", { class: "sub" }, "오늘 복용 일정을 불러오고 있어요."));
  const card = h("section", { class: "card today", "aria-labelledby": "today-title" },
    h("div", { class: "today-head" }, h("h2", { id: "today-title" }, "오늘의 복약"), count),
    h("div", { class: "bar", "aria-hidden": "true" }, bar),
    list,
    h("button", { class: "btn add-reminder", onclick: () => go("/reminder/new") }, "+ 복용 알림 추가"));

  const refresh = async () => {
    let doses;
    try {
      doses = await loadToday();
    } catch (e) {
      list.replaceChildren(h("p", { class: "sub" }, "복용 일정을 불러오지 못했어요. 인터넷 연결을 확인해 주세요."));
      return;
    }
    if (!doses) {
      card.remove();
      return;
    }
    const taken = doses.filter((d) => d.taken).length;
    count.textContent = `${taken} / ${doses.length} 완료`;
    count.setAttribute("aria-label", `오늘 복용 ${doses.length}회 중 ${taken}회 완료`);
    bar.style.width = doses.length ? `${Math.round((taken * 100) / doses.length)}%` : "0%";
    if (doses.length === 0) {
      list.replaceChildren(h("p", { class: "sub" }, "오늘은 복용할 약이 없어요."));
      return;
    }
    list.replaceChildren(...doses.map((dose) => doseRow(dose, refresh)));
  };
  refresh();
  return card;
}

// ── 화면: 복용 알림 추가 (앱의 AddMedicationReminderActivity와 같은 항목) ──

const DAY_NAMES = ["월", "화", "수", "목", "금", "토", "일"];

function reminderScreen() {
  const prefill = state.reminderPrefill || {};
  state.reminderPrefill = null;
  const draft = {
    drugName: prefill.drugName || "",
    medicationId: prefill.medicationId || "",
    dosage: "",
    startDate: isoDate(new Date()),
    endDate: null,
    days: [...EVERY_DAY],
    slots: [newSlot("08:00")],
    remindersEnabled: true,
  };
  const error = h("p", { class: "error", role: "alert" });

  const name = h("input", { type: "text", id: "rm-name", value: draft.drugName, autocomplete: "off",
    oninput: (e) => { draft.drugName = e.target.value; } });
  const dosage = h("input", { type: "text", id: "rm-dosage", placeholder: "예: 1정, 10mL", autocomplete: "off",
    oninput: (e) => { draft.dosage = e.target.value; } });

  // 복용 시간: 칸마다 시각 고르기 + 지우기
  const timeList = h("div", { class: "time-list" });
  const drawTimes = () => {
    timeList.replaceChildren(...draft.slots.map((slot, i) => h("div", { class: "time-row" },
      h("input", { type: "time", value: slot.time, "aria-label": `복용 시간 ${i + 1}`,
        onchange: (e) => { slot.time = e.target.value; } }),
      draft.slots.length > 1 ? h("button", {
        class: "icon-btn", type: "button", "aria-label": `복용 시간 ${i + 1} 지우기`,
        onclick: () => { draft.slots.splice(i, 1); drawTimes(); },
      }, "✕") : null)));
  };
  drawTimes();
  const addTime = h("button", { class: "btn", type: "button", onclick: () => {
    draft.slots.push(newSlot(""));
    drawTimes();
    timeList.lastChild.querySelector("input").focus();
  } }, "+ 시간 추가");

  // 반복 요일: 누를 때마다 켜고 끈다
  const days = h("div", { class: "days", role: "group", "aria-label": "반복 요일" },
    DAY_NAMES.map((label, i) => {
      const day = i + 1;
      const button = h("button", { class: "day on", type: "button", "aria-pressed": "true", "aria-label": `${label}요일` }, label);
      button.addEventListener("click", () => {
        const on = !draft.days.includes(day);
        draft.days = on ? [...draft.days, day] : draft.days.filter((d) => d !== day);
        button.classList.toggle("on", on);
        button.setAttribute("aria-pressed", String(on));
      });
      return button;
    }));

  // 기간: 시작일, 종료일(없음이 기본)
  const start = h("input", { type: "date", id: "rm-start", value: draft.startDate,
    onchange: (e) => { draft.startDate = e.target.value || isoDate(new Date()); } });
  const end = h("input", { type: "date", id: "rm-end", disabled: true,
    onchange: (e) => { draft.endDate = e.target.value || null; } });
  const noEnd = h("input", { type: "checkbox", id: "rm-noend", checked: true, onchange: (e) => {
    end.disabled = e.target.checked;
    draft.endDate = e.target.checked ? null : (end.value || null);
  } });

  const notify = h("input", { type: "checkbox", id: "rm-notify", role: "switch", checked: true,
    onchange: (e) => { draft.remindersEnabled = e.target.checked; } });

  const save = h("button", { class: "btn primary", type: "submit" }, "저장하기");
  const form = h("form", {
    class: "reminder-form",
    // 브라우저 기본 검사 대신 앱과 같은 문장으로 읽어 준다
    novalidate: true,
    onsubmit: async (event) => {
      event.preventDefault();
      const issue = validateDraft(draft);
      if (issue) {
        error.textContent = issue.message;
        speak(issue.message);
        return;
      }
      save.disabled = true;
      try {
        await addSchedule(draft);
        // 화면을 바꾸면 읽던 말이 끊기므로 홈을 그린 뒤 읽는다
        state.announce = `${draft.drugName.trim()} 복용 알림을 저장했어요.`;
        go("/home");
      } catch (e) {
        error.textContent = "저장하지 못했어요. 인터넷 연결을 확인하고 다시 눌러 주세요.";
        speak(error.textContent);
        save.disabled = false;
      }
    },
  },
  h("h2", { class: "section-title" }, "약 정보"),
  h("div", { class: "card fields" },
    h("label", { for: "rm-name" }, "약 이름"), name,
    h("label", { for: "rm-dosage" }, "1회 복용량"), dosage),
  h("h2", { class: "section-title" }, "복용 시간"),
  h("div", { class: "card fields" }, timeList, addTime),
  h("h2", { class: "section-title" }, "반복 요일"),
  h("div", { class: "card fields" }, h("p", { class: "sub" }, "약을 복용할 요일을 선택해 주세요."), days),
  h("h2", { class: "section-title" }, "복용 기간"),
  h("div", { class: "card fields" },
    h("label", { for: "rm-start" }, "시작일"), start,
    h("label", { for: "rm-end" }, "종료일"), end,
    h("label", { class: "check", for: "rm-noend" }, noEnd, h("span", {}, "종료일 없음"))),
  h("h2", { class: "section-title" }, "알림"),
  h("div", { class: "card fields" },
    h("label", { class: "check switch-row", for: "rm-notify" },
      h("span", { class: "grow" }, h("span", { class: "title" }, "복용 시간 알림"),
        h("span", { class: "desc" }, "알림은 같은 계정으로 로그인한 안드로이드 앱에서 울려요.")),
      notify)),
  error,
  save);

  render(header("복용 알림 추가"), form);
  speak("복용 알림 추가 화면입니다. 약 이름과 복용량, 시간을 입력하고 저장하기를 눌러 주세요.");
}

function doseRow(dose, refresh) {
  const time = timeText(dose.time);
  const detail = [dose.drugName, dose.dosage].filter(Boolean).join(" · ");
  const button = h("button", {
    class: dose.taken ? "dose-btn taken" : "dose-btn",
    "aria-label": dose.taken
      ? `${dose.drugName}, ${time}, 복용 완료. 누르면 복용 완료를 취소할 수 있어요`
      : `${dose.drugName}, ${time}. 누르면 복용 완료로 기록해요`,
    onclick: () => onDoseTap(dose, refresh),
  }, dose.taken ? "복용완료" : "복용하기");
  return h("div", { class: "dose-row" },
    h("span", { class: "circle small" }, icon("pill")),
    h("span", { class: "grow" },
      h("span", { class: "title" }, `${periodOf(dose.time)} 복약 `, h("span", { class: "time" }, time)),
      h("span", { class: "desc" }, detail)),
    button);
}

function onDoseTap(dose, refresh) {
  const time = timeText(dose.time);
  const save = async (action, message) => {
    try {
      await action(dose);
      closeDialog();
      await refresh();
      speak(message);
    } catch (e) {
      closeDialog();
      speak("기록하지 못했어요. 인터넷 연결을 확인하고 다시 눌러 주세요.");
    }
  };
  if (dose.taken) {
    confirmDialog("복용 완료 취소", `${dose.drugName} ${time} 복용 완료 기록을 취소할까요?`, "기록 취소",
      () => save(cancelTaken, "복용 완료를 취소했어요."));
  } else if (intakeDecision(dose) === "early") {
    confirmDialog("예정 시각 전이에요", `${dose.drugName}, ${time} 예정이에요. 지금 복용 완료로 기록할까요?`,
      "복용 완료로 기록", () => save(markTaken, `${dose.drugName} 복용 완료로 기록했어요.`));
  } else {
    save(markTaken, `${dose.drugName} 복용 완료로 기록했어요.`);
  }
}

// ── 화면: 촬영 (알약·약봉투 공용) ──────────────────────────────

const CAPTURE = {
  pill: {
    title: "알약 사진 등록",
    description: "알약 한 개만 어두운 천이나 종이 위에 놓고, 가까이서 선명하게 찍어 주세요.",
    emptyTitle: "촬영한 알약 사진이 여기에 표시돼요",
    emptyDesc: "흰 알약은 검은 바탕에서 가장 잘 보여요.",
    tip: "촬영 팁\n• 어두운 단색 천이나 종이 위에 놓고 촬영\n• 화면에는 알약 한 개만 (다른 약은 치워 주세요)\n• 유리나 반짝이는 탁자는 조명이 비쳐요. 천을 깔아 주세요\n• 글자나 숫자가 있는 면이 위로 오게\n• 알약이 화면의 4분의 1쯤 차도록 가까이",
    voice: "알약 한 개만 어두운 천이나 종이 위에 놓고, 글자가 있는 면을 위로 해서 가까이 찍어 주세요.",
    start: "분석 시작",
    first: "먼저 알약 사진을 선택해 주세요.",
    run: analyzePill,
  },
  bag: {
    title: "약 봉투 사진 등록",
    description: "약 이름과 복용 정보가 잘 보이도록 약 봉투 전체를 선명하게 촬영해 주세요.",
    emptyTitle: "촬영한 약 봉투 사진이 여기에 표시돼요",
    emptyDesc: "약 이름과 복용 정보가 보이도록 촬영해 주세요.",
    tip: "촬영 팁\n• 약 봉투를 평평하게 펴고 전체가 화면에 들어오게\n• 약 이름, 하루 횟수, 일수가 적힌 면을 촬영\n• 밝은 곳에서 흔들리지 않게\n• 빛이 비쳐 글자가 하얗게 보이지 않게",
    voice: "약 봉투를 평평하게 펴고, 약 이름이 적힌 면 전체가 화면에 들어오게 찍어 주세요.",
    start: "약 정보 분석 시작",
    first: "먼저 약 봉투 사진을 선택해 주세요.",
    run: analyzeBag,
  },
};

function captureScreen(kind) {
  const c = CAPTURE[kind];
  let photo = null;
  const preview = h("div", { class: "preview" },
    h("span", { class: "circle" }, icon(kind === "pill" ? "pill" : "bag")),
    h("p", { class: "empty-title" }, c.emptyTitle),
    h("p", { class: "empty-desc" }, c.emptyDesc));
  const start = h("button", {
    class: "btn primary", disabled: true,
    onclick: () => (photo ? c.run(photo) : speak(c.first)),
  }, c.start);

  const choose = (file) => {
    if (!file) {
      return;
    }
    photo = file;
    if (state.photoUrl) {
      URL.revokeObjectURL(state.photoUrl);
    }
    state.photoUrl = URL.createObjectURL(file);
    preview.replaceChildren(h("img", { src: state.photoUrl, alt: kind === "pill" ? "고른 알약 사진" : "고른 약 봉투 사진" }));
    start.disabled = false;
    speak("사진을 넣었어요. 아래의 " + c.start + " 버튼을 눌러 주세요.");
  };
  // capture 속성: 휴대폰에서 바로 뒤쪽 카메라를 연다
  const cameraInput = h("input", { type: "file", accept: "image/*", capture: "environment",
    onchange: (e) => choose(e.target.files[0]) });
  const galleryInput = h("input", { type: "file", accept: "image/*",
    onchange: (e) => choose(e.target.files[0]) });

  render(
    header(c.title),
    h("p", { class: "sub" }, c.description),
    preview,
    h("div", { class: "row", style: "margin-top:16px" },
      h("button", { class: "btn", onclick: () => { speak(c.voice); cameraInput.click(); } }, icon("camera"), "카메라로 촬영"),
      h("button", { class: "btn", onclick: () => galleryInput.click() }, icon("gallery"), "갤러리에서 선택")),
    cameraInput, galleryInput,
    h("div", { class: "tips" }, c.tip),
    start);
}

// ── 화면: 분석 중 ───────────────────────────────────────────

function analyzingScreen(title, onCancel) {
  const status = h("p", { "aria-live": "polite" }, "잠시만 기다려 주세요.");
  const headline = h("h2", {}, title);
  const spinner = h("div", { class: "spinner", role: "progressbar", "aria-label": "분석 중" });
  const cancel = h("button", { class: "btn", onclick: onCancel }, "분석 취소");
  render(
    header(title === "알약을 분석하고 있어요" ? "알약 분석" : "약 봉투 분석", { back: false }),
    h("div", { class: "analyzing" },
      state.photoUrl ? h("img", { src: state.photoUrl, alt: "분석 중인 사진" }) : null,
      spinner, headline, status),
    cancel);
  return {
    say(message) {
      status.textContent = message;
      speak(message);
    },
    fail(message) {
      spinner.remove();
      headline.textContent = "분석하지 못했어요";
      status.textContent = message;
      cancel.textContent = "다시 찍기";
      speak(message);
    },
  };
}

function startAnalysis(title) {
  if (state.controller) {
    state.controller.abort();
  }
  const controller = new AbortController();
  state.controller = controller;
  // 취소·다시 찍기: 같은 주소의 촬영 화면을 다시 그린다
  const view = analyzingScreen(title, () => {
    controller.abort();
    route();
  });
  return { view, signal: controller.signal };
}

function isAbort(e) {
  return e && e.name === "AbortError";
}

// ── 알약 분석 ───────────────────────────────────────────────

async function analyzePill(file) {
  const { view, signal } = startAnalysis("알약을 분석하고 있어요");
  try {
    view.say("알약 사진을 보내고 있어요");
    const jpeg = await toUploadJpeg(file);
    const accepted = await api.requestPillIdentification(jpeg);
    view.say("알약 모양과 글자를 살펴보고 있어요");
    const job = await api.poll(() => api.getPillJob(accepted.jobId),
      (j) => j && j.status !== "PENDING" && j.status !== "PROCESSING", accepted.pollAfterMs, 90000, signal);
    if (job.status === "FAILED") {
      throw new api.ApiError(job.ttsScript || "알약을 분석하지 못했어요. 다시 찍어 주세요.", 0);
    }
    const picked = pickCandidates(job);
    if (job.status === "NOT_FOUND" || picked.length === 0) {
      throw new api.ApiError(job.ttsScript || "어떤 약인지 찾지 못했어요. 알약 앞면이 잘 보이게 다시 찍어 주세요.", 0);
    }
    view.say("약 정보를 찾고 있어요");
    const drugs = [];
    for (const c of picked) {
      drugs.push(await loadPillDrug(c));
    }
    if (signal.aborted) {
      return;
    }
    state.drugs = drugs;
    // 서버 점수는 확률이 아니라 닮은 정도라서 "일치도"라고 쓴다 (앱 PillViewModel.note와 같다)
    state.notes = picked.map((c) => [`일치도 ${Math.round((c.matchScore || 0) * 100)}%`, c.entpName].filter(Boolean).join(" · "));
    state.candidates = drugs.length > 1;
    if (drugs.length === 1) {
      state.summary = job.ttsScript || `${displayName(drugs[0].name)} 같아요. 약 설명과 주의사항을 확인해 보세요.`;
      location.replace("#/detail/0");
    } else {
      state.summary = `비슷한 약이 ${drugs.length}개 있어요. 하나씩 눌러 모양과 정보를 비교해 보세요. 확실하지 않으면 약사에게 확인해 주세요. `
        + drugs.map((d, i) => `${i + 1}번, ${displayName(d.name)}, ${state.notes[i].split(" · ")[0]}.`).join(" ");
      location.replace("#/results");
    }
  } catch (e) {
    if (!isAbort(e)) {
      view.fail(e.speech || "알약을 분석하지 못했어요. 다시 찍어 주세요.");
    }
  }
}

/** 서버가 확신하면 1위만, 아니면 위에서부터 3개 (앱의 PillViewModel.pick과 같다) */
function pickCandidates(job) {
  const all = job.candidates || [];
  if (!job.requiresUserSelection && job.topMatch && job.topMatch.itemSeq) {
    return [job.topMatch];
  }
  const out = all.filter((c) => c.itemSeq).slice(0, MAX_CANDIDATES);
  if (out.length === 0 && job.topMatch && job.topMatch.itemSeq) {
    out.push(job.topMatch);
  }
  return out;
}

async function loadPillDrug(candidate) {
  try {
    const info = await api.getMedication(candidate.itemSeq);
    return toDrug({
      name: info.itemName,
      entpName: info.entpName,
      etcOtc: info.etcOtcName,
      sections: info.sections,
    });
  } catch (e) {
    // 약 정보를 못 받아도 이름은 보여 준다
    return toDrug({ name: candidate.itemName, entpName: candidate.entpName, sections: [] });
  }
}

// ── 약봉투 분석 ─────────────────────────────────────────────

async function analyzeBag(file) {
  const { view, signal } = startAnalysis("약 봉투를 분석하고 있어요");
  try {
    view.say("약봉투를 읽고 있어요");
    const jpeg = await toUploadJpeg(file);
    const accepted = await api.requestBagRecognition(jpeg);
    view.say("약 정보를 찾고 있어요");
    // 서버 인식(CLOVA + 정리)이 보통 10~30초 걸린다
    const job = await api.poll(() => api.getBagJob(accepted.jobId),
      (j) => j && j.status !== "PROCESSING", accepted.pollAfterMs, 150000, signal);
    if (job.status === "FAILED") {
      throw new api.ApiError((job.error && job.error.ttsMessage) || "약봉투를 읽지 못했어요. 다시 찍어 주세요.", 0);
    }
    const items = (job.items || []).filter((it) => !it.excluded);
    if (items.length === 0) {
      throw new api.ApiError("약 이름을 찾지 못했어요. 약봉투를 다시 찍어 주세요.", 0);
    }
    if (signal.aborted) {
      return;
    }
    state.drugs = items.map(bagItemToDrug);
    state.notes = null;
    state.candidates = false;
    state.summary = job.summaryTtsScript || `약 ${items.length}개를 찾았어요. 약을 누르면 자세한 정보를 볼 수 있어요.`;
    location.replace("#/results");
  } catch (e) {
    if (!isAbort(e)) {
      view.fail(e.speech || "약봉투를 읽지 못했어요. 다시 찍어 주세요.");
    }
  }
}

function bagItemToDrug(item) {
  return toDrug({
    name: item.itemName || item.refinedName || item.rawText || "이름을 읽지 못한 약",
    entpName: item.entpName,
    dosage: item.displayText || item.instructions,
    bagCautions: (item.cautions || []).filter((c) => c && c.trim()),
    needsReview: item.needsReview,
    sections: item.sections,
  });
}

// ── 약 정보 모양 맞추기 ──────────────────────────────────────

function section(sections, key) {
  return (sections || []).find((s) => s.key === key) || null;
}

function text(s) {
  return s && s.text && s.text.trim() ? s.text.trim() : "";
}

/** 서버가 짧게 줄인 글을 줬을 때의 원문 ("전체 보기"). 없으면 "" */
function fullOf(s) {
  return s && s.fullText && s.fullText.trim() ? s.fullText.trim() : "";
}

/**
 * 화면용 약 이름 (앱 DrugNames.display와 같은 규칙): 괄호 속 성분명·수출명을 빼고, 단위는 mg·g·mL로,
 * 제형과 함량 사이를 띄운다. "삼성로수바스타틴정5밀리그램(로수바스타틴칼슘)" → "삼성로수바스타틴정 5mg"
 */
function displayName(name) {
  const original = (name || "").trim();
  let s = original;
  for (let before = ""; before !== s;) {
    before = s;
    s = s.replace(/\s*[([][^()[\]]*[)\]]/g, "");
  }
  s = s.replace(/마이크로그(램|람)/g, "μg").replace(/밀리그(램|람)/g, "mg").replace(/밀리리터/g, "mL")
    .replace(/([\d.])\s*그(램|람)/g, "$1g").replace(/([\d.])\s*mg/gi, "$1mg").replace(/([\d.])\s*ml\b/gi, "$1mL")
    .replace(/(\d)\s+(mg|g|μg|mL|IU|%)/g, "$1$2")
    .replace(/([가-힣])(?=[\d.,/]+(mg|g|μg|mL|IU|%))/g, "$1 ")
    .replace(/\s+/g, " ").trim();
  return s || original;
}

/** 서버 결과 → 화면용 약. 이름·용법은 봉투(있으면), 설명·주의사항은 서버의 공공데이터 sections */
function toDrug({ name, entpName, etcOtc, dosage, bagCautions = [], needsReview = false, sections = [] }) {
  const caution = section(sections, "CAUTION");
  const cautionText = text(caution);
  const warning = [...bagCautions, cautionText].filter(Boolean).join("\n");
  const full = caution && caution.fullText ? [...bagCautions, caution.fullText.trim()].join("\n") : "";
  const extra = (sections || []).filter((s) => s.key === "INTERACTION" || s.key === "SIDE_EFFECT")
    .filter((s) => text(s)).map((s) => ({ title: s.title, body: text(s) }));
  return {
    name: name || "",
    entpName: entpName || "",
    etcOtc: etcOtc || "",
    needsReview,
    description: text(section(sections, "DESCRIPTION")) || NO_OFFICIAL_INFO,
    descriptionFull: fullOf(section(sections, "DESCRIPTION")),
    dosage: (dosage && dosage.trim()) || text(section(sections, "USE_METHOD")),
    storage: text(section(sections, "STORAGE")),
    warning,
    warningFull: full,
    ingredient: text(section(sections, "INGREDIENT")),
    ingredientFull: fullOf(section(sections, "INGREDIENT")),
    extra,
  };
}

// ── 화면: 결과 목록 ──────────────────────────────────────────

function resultsScreen() {
  if (state.drugs.length === 0) {
    go("/home");
    return;
  }
  const list = state.drugs.map((drug, i) => {
    const info = state.candidates ? state.notes[i] : drug.dosage;
    return h("button", { class: "card-btn", onclick: () => go("/detail/" + i) },
      h("span", { class: "circle" }, icon("pill")),
      h("span", { class: "grow" },
        h("span", { class: "title" }, displayName(drug.name), drug.needsReview ? h("span", { class: "badge" }, "확인 필요") : null),
        info ? h("span", { class: "desc" }, info) : null),
      icon("chevron", "chev"));
  });
  render(
    header("분석 결과"),
    h("div", { class: "card summary" },
      h("span", { class: "circle" }, icon("pill")),
      h("span", { class: "grow" },
        h("strong", {}, state.candidates ? "비슷한 약" : "인식된 약"),
        h("div", { class: "sub", style: "margin-top:2px" },
          state.candidates ? "비슷한 약이에요. 알약 모양을 비교해 보세요." : "약 봉투에서 확인된 의약품이에요.")),
      h("span", { class: "count" }, `총 ${state.drugs.length}개`)),
    state.candidates ? h("p", { class: "notice" }, "사진만으로는 확실하지 않아요. 복용 전에 약사에게 꼭 확인해 주세요.") : null,
    h("h2", { class: "section-title" }, "약 목록"),
    ...list);
  speak(state.summary);
}

// ── 화면: 약 상세 ───────────────────────────────────────────

function detailScreen(index) {
  const drug = state.drugs[index];
  if (!drug) {
    go("/home");
    return;
  }
  const cards = [
    ["약 성분", "주요 성분을 확인해요", drug.ingredient, drug.ingredientFull],
    ["약 설명", "효능과 특징을 확인해요", drug.description, drug.descriptionFull],
    ["복용방법", "복용 시간과 용량을 확인해요", drug.dosage, ""],
    ["보관방법", "올바른 보관 방법을 확인해요", drug.storage, ""],
  ].map(([title, desc, body, full]) => infoCard(title, desc, () => showText(title, body, full)));
  for (const e of drug.extra) {
    cards.push(infoCard(e.title, "공공데이터의 내용이에요", () => showText(e.title, e.body)));
  }
  render(
    header(displayName(drug.name)),
    h("div", { class: "card drug-head" },
      h("span", { class: "circle" }, icon("pill")),
      h("h2", {}, displayName(drug.name)),
      h("p", {}, [drug.entpName, drug.etcOtc].filter(Boolean).join(" · ") || "의약품 상세 정보")),
    h("h2", { class: "section-title" }, "약 정보"),
    ...cards,
    h("h2", { class: "section-title" }, "복용 시 주의"),
    h("button", { class: "card-btn soft", onclick: () => showWarning(drug) },
      h("span", { class: "circle" }, h("strong", { style: "font-size:22px" }, "!")),
      h("span", { class: "grow" }, h("span", { class: "title" }, "주의사항"), h("span", { class: "desc" }, "복용 전 꼭 확인해 주세요")),
      icon("chevron", "chev")),
    loginRequired ? h("button", { class: "btn primary", onclick: () => {
      state.reminderPrefill = { drugName: displayName(drug.name) };
      go("/reminder/new");
    } }, "복용 알림 만들기") : null);
  if (state.drugs.length === 1 && state.summary && !state.candidates) {
    speak(state.summary);
    state.summary = "";
  } else {
    speak(displayName(drug.name) + ". 카드를 누르면 내용을 읽어 드려요.");
  }
}

function infoCard(title, desc, onclick) {
  return h("button", { class: "card-btn", onclick },
    h("span", { class: "grow" }, h("span", { class: "title" }, title), h("span", { class: "desc" }, desc)),
    icon("chevron", "chev"));
}

/** 허가정보처럼 원문이 긴 약은 중요한 항목(경고·금기·고령자)을 먼저 보여 주고 "전체 보기"로 원문을 연다 */
function showWarning(drug) {
  if (!drug.warningFull) {
    showText("주의사항", drug.warning);
    return;
  }
  openDialog("주의사항 (중요한 것만)", drug.warning,
    "주의사항 중 꼭 알아야 할 것입니다. " + spokenPart(drug.warning),
    { label: "전체 보기", action: () => showText("주의사항 전체", drug.warningFull) });
}

/** full: 짧게 줄인 글의 원문. 있으면 "전체 보기"로 연다 */
function showText(title, body, full = "") {
  const content = body && body.trim() && body !== NO_OFFICIAL_INFO ? body.trim() : MSG_EMPTY;
  const spoken = title + "입니다. " + spokenPart(content.replace(/• /g, "").replace(/\n/g, ", "));
  openDialog(title, content, spoken,
    full ? { label: "전체 보기", action: () => showText(title + " 전체", full) } : null);
}

function openDialog(title, body, spoken, extra = null) {
  closeDialog();
  const titleId = "dialog-title";
  const close = h("button", { class: "btn primary", onclick: closeDialog }, "닫기");
  const second = extra
    ? h("button", { class: "btn", onclick: extra.action }, extra.label)
    : h("button", { class: "btn", onclick: () => speak(spoken) }, "다시 듣기");
  const dialog = h("div", { class: "dialog", role: "dialog", "aria-modal": "true", "aria-labelledby": titleId },
    h("h2", { id: titleId }, title),
    h("div", { class: "body", tabindex: "0" }, body),
    h("div", { class: "actions" }, second, close));
  const backdrop = h("div", { class: "dialog-backdrop", onclick: (e) => { if (e.target === backdrop) closeDialog(); } }, dialog);
  backdrop.addEventListener("keydown", (e) => { if (e.key === "Escape") closeDialog(); });
  dialogRoot.replaceChildren(backdrop);
  close.focus();
  speak(spoken);
}

/** 확인이 필요한 일 (복용 완료 취소, 예정 시각 전 기록). 누르는 곳이 큰 두 버튼 */
function confirmDialog(title, message, confirmLabel, onConfirm) {
  closeDialog();
  const titleId = "dialog-title";
  const keep = h("button", { class: "btn", onclick: closeDialog }, "닫기");
  const ok = h("button", { class: "btn primary", onclick: onConfirm }, confirmLabel);
  const dialog = h("div", { class: "dialog", role: "alertdialog", "aria-modal": "true", "aria-labelledby": titleId },
    h("h2", { id: titleId }, title),
    h("div", { class: "body" }, message),
    h("div", { class: "actions" }, keep, ok));
  const backdrop = h("div", { class: "dialog-backdrop", onclick: (e) => { if (e.target === backdrop) closeDialog(); } }, dialog);
  backdrop.addEventListener("keydown", (e) => { if (e.key === "Escape") closeDialog(); });
  dialogRoot.replaceChildren(backdrop);
  ok.focus();
  speak(message);
}

function closeDialog() {
  if (dialogRoot.firstChild) {
    dialogRoot.replaceChildren();
    stopSpeaking();
  }
}

// ── 이동 ────────────────────────────────────────────────────

function route() {
  if (loginRequired && !currentUser()) {
    loginScreen();
    return;
  }
  const path = location.hash.replace(/^#/, "") || "/home";
  const detail = path.match(/^\/detail\/(\d+)$/);
  if (path === "/pill") {
    captureScreen("pill");
  } else if (path === "/bag") {
    captureScreen("bag");
  } else if (path === "/reminder/new" && loginRequired) {
    reminderScreen();
  } else if (path === "/results") {
    resultsScreen();
  } else if (detail) {
    detailScreen(Number(detail[1]));
  } else {
    homeScreen();
  }
}

window.addEventListener("hashchange", () => {
  if (state.controller && !location.hash.startsWith("#/results") && !location.hash.startsWith("#/detail")) {
    state.controller.abort();
  }
  route();
});

if ("serviceWorker" in navigator) {
  navigator.serviceWorker.register("sw.js").catch(() => { /* 홈 화면 추가만 못 할 뿐 동작은 같다 */ });
}

(async () => {
  try {
    loginRequired = await initAuth();
  } catch (e) {
    loginRequired = false;
  }
  route();
})();
