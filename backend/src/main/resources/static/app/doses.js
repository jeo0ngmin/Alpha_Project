// 오늘 복용 회차와 복용 완료 기록 (앱의 MedicationRepository·DayPlanner와 같은 규칙, README 9-2).
// 경로: users/{uid}/medicationSchedules/{버전 id}, users/{uid}/medicationIntakes/{회차 키}
// 화면(app.js)은 Firestore를 직접 부르지 않고 이 파일의 함수만 쓴다.
import { currentUser, FIREBASE_VERSION, getFirebaseApp } from "./auth.js";

const STATUS_TAKEN = "taken";
const STATUS_CANCELLED = "cancelled";

let fs = null;
let db = null;

async function store() {
  if (!db) {
    const app = getFirebaseApp();
    if (!app) {
      return null;
    }
    fs = await import(`https://www.gstatic.com/firebasejs/${FIREBASE_VERSION}/firebase-firestore.js`);
    db = fs.getFirestore(app);
  }
  return db;
}

// ── 날짜·시각 (기기 시간대 기준) ──────────────────────────────

function pad(n) {
  return String(n).padStart(2, "0");
}

/** "2026-11-26" */
export function isoDate(d) {
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
}

/** 앱의 Occurrences.key와 같다: seriesId_slotId_20261126 */
function occurrenceKey(seriesId, slotId, dateText) {
  return `${seriesId}_${slotId}_${dateText.replace(/-/g, "")}`;
}

/** "08:00" → 그날 그 시각 */
function at(dateText, time) {
  const [y, m, d] = dateText.split("-").map(Number);
  const [hh, mm] = String(time).split(":").map(Number);
  return new Date(y, m - 1, d, hh, mm);
}

/** "오전 08:00" (앱 화면의 DoseText.clock과 같은 모양) */
export function timeText(time) {
  const [hh, mm] = String(time).split(":").map(Number);
  const half = hh < 12 ? "오전" : "오후";
  const h12 = hh % 12 === 0 ? 12 : hh % 12;
  return `${half} ${pad(h12)}:${pad(mm)}`;
}

/** "아침", "점심", "저녁", "자기 전" — 시각으로만 나눈다 (앱 홈과 같다) */
export function periodOf(time) {
  const hour = Number(String(time).split(":")[0]);
  if (hour >= 4 && hour < 11) return "아침";
  if (hour >= 11 && hour < 16) return "점심";
  if (hour >= 16 && hour < 21) return "저녁";
  return "자기 전";
}

/** 앱의 MedicationSchedule.runsOn. 요일은 1=월 … 7=일 */
function runsOn(schedule, dateText, isoDay) {
  if (schedule.deleted || dateText < schedule.startDate) {
    return false;
  }
  if (schedule.endDate && dateText > schedule.endDate) {
    return false;
  }
  return (schedule.daysOfWeek || []).map(Number).includes(isoDay);
}

// ── 읽기 ────────────────────────────────────────────────────

/**
 * 오늘 회차 목록. 로그인하지 않았으면 null.
 * 각 항목: { key, scheduleId, seriesId, slotId, date, time, drugName, dosage, taken, record }
 */
export async function loadToday(now = new Date()) {
  const user = currentUser();
  const database = await store();
  if (!user || !database) {
    return null;
  }
  const dateText = isoDate(now);
  const isoDay = now.getDay() === 0 ? 7 : now.getDay();
  const base = fs.collection(database, "users", user.uid, "medicationSchedules");
  const intakeBase = fs.collection(database, "users", user.uid, "medicationIntakes");
  const [scheduleSnap, intakeSnap] = await Promise.all([
    fs.getDocs(base),
    fs.getDocs(fs.query(intakeBase, fs.where("scheduledDate", "==", dateText))),
  ]);

  const records = new Map();
  intakeSnap.forEach((doc) => records.set(doc.id, doc.data()));

  const items = new Map();
  scheduleSnap.forEach((doc) => {
    const s = doc.data();
    if (!s || !s.seriesId || !Array.isArray(s.slots) || !runsOn(s, dateText, isoDay)) {
      return;
    }
    for (const slot of s.slots) {
      const key = occurrenceKey(s.seriesId, slot.slotId, dateText);
      const record = records.get(key) || null;
      const taken = !!record && record.status === STATUS_TAKEN;
      // 복용 완료 기록은 기록에 남긴 이름·복용량·시각을 쓴다 (일정을 고쳐도 그대로 보인다)
      items.set(key, {
        key, scheduleId: doc.id, seriesId: s.seriesId, slotId: slot.slotId, date: dateText,
        time: taken ? record.scheduledTime : slot.time,
        drugName: taken ? record.drugName : s.drugName,
        dosage: taken ? record.dosage : s.dosage,
        taken, record,
      });
    }
  });
  // 일정이 끝났거나 지워졌어도 오늘 복용 완료한 기록은 보여 준다
  for (const [key, record] of records) {
    if (record.status === STATUS_TAKEN && !items.has(key)) {
      items.set(key, {
        key, scheduleId: record.scheduleId, seriesId: record.seriesId, slotId: record.slotId, date: dateText,
        time: record.scheduledTime, drugName: record.drugName, dosage: record.dosage, taken: true, record,
      });
    }
  }
  return [...items.values()].sort((a, b) => a.time.localeCompare(b.time) || a.drugName.localeCompare(b.drugName));
}

// ── 복용 알림(일정) 추가 — 앱의 ScheduleValidator·ScheduleVersioning.fromDraft와 같다 ──

export const EVERY_DAY = [1, 2, 3, 4, 5, 6, 7];

/** 새 시각 칸. slotId는 시각을 고쳐도 유지되어 같은 회차를 가리킨다 */
export function newSlot(time) {
  return { slotId: crypto.randomUUID(), time };
}

/** 입력 검증. 문제가 있으면 { field, message }, 없으면 null */
export function validateDraft(draft) {
  if (!draft.drugName.trim()) return { field: "name", message: "약 이름을 입력해 주세요." };
  if (!draft.dosage.trim()) return { field: "dosage", message: "1회 복용량을 입력해 주세요." };
  if (draft.endDate && draft.endDate < draft.startDate) {
    return { field: "end", message: "종료일은 시작일보다 빠를 수 없어요." };
  }
  if (draft.days.length === 0) return { field: "days", message: "반복할 요일을 하나 이상 골라 주세요." };
  if (draft.endDate && !hasDayInRange(draft)) {
    return { field: "days", message: "시작일과 종료일 사이에 고른 요일이 없어요." };
  }
  const times = draft.slots.map((s) => s.time).filter(Boolean);
  if (times.length === 0) return { field: "times", message: "알림 시간을 하나 이상 추가해 주세요." };
  if (new Set(times).size !== times.length) return { field: "times", message: "같은 시간이 두 번 들어 있어요." };
  return null;
}

function hasDayInRange(draft) {
  const date = at(draft.startDate, "12:00");
  for (let i = 0; i < 7 && isoDate(date) <= draft.endDate; i++, date.setDate(date.getDate() + 1)) {
    if (draft.days.includes(date.getDay() === 0 ? 7 : date.getDay())) {
      return true;
    }
  }
  return false;
}

/** 새 일정을 저장한다. 앱이 다음 동기화 때 받아 알림을 건다 */
export async function addSchedule(draft) {
  const user = currentUser();
  const database = await store();
  const id = crypto.randomUUID();
  const now = Date.now();
  await fs.setDoc(fs.doc(database, "users", user.uid, "medicationSchedules", id), {
    userId: user.uid,
    seriesId: id,
    medicationId: draft.medicationId || "",
    drugName: draft.drugName.trim(),
    dosage: draft.dosage.trim(),
    startDate: draft.startDate,
    endDate: draft.endDate || null,
    daysOfWeek: [...draft.days].sort((a, b) => a - b),
    slots: draft.slots.filter((s) => s.time).map((s) => ({ slotId: s.slotId, time: s.time })),
    timeZone: Intl.DateTimeFormat().resolvedOptions().timeZone || "Asia/Seoul",
    remindersEnabled: !!draft.remindersEnabled,
    deleted: false,
    createdAt: fs.Timestamp.fromMillis(now),
    updatedAt: now,
  });
}

// ── 쓰기 ────────────────────────────────────────────────────

/** 앱의 IntakePolicy: 예정 시각 전이면 "early" (사용자 확인을 거친다) */
export function intakeDecision(dose, now = new Date()) {
  return now < at(dose.date, dose.time) ? "early" : "allowed";
}

/** 복용 완료로 기록한다. 같은 회차는 문서 id가 같아 두 번 눌러도 하나뿐이다 */
export async function markTaken(dose) {
  const user = currentUser();
  const database = await store();
  const now = Date.now();
  await fs.setDoc(fs.doc(database, "users", user.uid, "medicationIntakes", dose.key), {
    userId: user.uid,
    scheduleId: dose.scheduleId,
    seriesId: dose.seriesId,
    slotId: dose.slotId,
    scheduledDate: dose.date,
    scheduledTime: dose.time,
    timeZone: Intl.DateTimeFormat().resolvedOptions().timeZone || "Asia/Seoul",
    drugName: dose.drugName,
    dosage: dose.dosage,
    status: STATUS_TAKEN,
    takenAt: fs.Timestamp.fromMillis(now),
    updatedAt: now,
  });
}

/** 복용 완료를 취소한다 (기록은 지우지 않고 cancelled로 둔다 — 앱과 같다) */
export async function cancelTaken(dose) {
  const user = currentUser();
  const database = await store();
  const now = Date.now();
  await fs.setDoc(fs.doc(database, "users", user.uid, "medicationIntakes", dose.key), {
    ...dose.record,
    userId: user.uid,
    status: STATUS_CANCELLED,
    takenAt: null,
    updatedAt: now,
  });
}
