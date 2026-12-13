// MediMate 백엔드 API (앱의 MedimateApi와 같은 경로). 웹앱이 같은 서버에서 열리므로 주소는 "/"부터 쓴다.
import { idToken } from "./auth.js";

const MSG_NETWORK = "서버에 연결하지 못했어요. 인터넷 연결을 확인하고 다시 시도해 주세요.";
const MSG_FAILED = "요청을 처리하지 못했어요. 잠시 후 다시 시도해 주세요.";

/** 사용자에게 그대로 읽어 줄 문장(speech)을 담은 오류 */
export class ApiError extends Error {
  constructor(speech, status) {
    super(speech);
    this.speech = speech;
    this.status = status;
  }
}

async function request(path, options = {}, retried = false) {
  const headers = new Headers(options.headers || {});
  const token = await idToken(retried);
  if (token) {
    headers.set("Authorization", "Bearer " + token);
  }
  let response;
  try {
    response = await fetch(path, { ...options, headers });
  } catch (e) {
    throw new ApiError(MSG_NETWORK, 0);
  }
  // 로그인 토큰이 만료됐으면 새로 받아 한 번만 다시 보낸다
  if (response.status === 401 && token && !retried) {
    return request(path, options, true);
  }
  let body = null;
  try {
    body = await response.json();
  } catch (e) {
    // 본문이 JSON이 아니면 아래에서 일반 안내로 처리한다
  }
  if (response.ok && body && body.success) {
    return body.data;
  }
  const speech = body && body.error && body.error.ttsMessage;
  throw new ApiError(speech || MSG_FAILED, response.status);
}

function json(method, path, data) {
  return request(path, {
    method,
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(data),
  });
}

/** purpose: "PILL" | "MEDICATION_BAG". 돌려주는 값은 fileId */
export async function uploadPhoto(jpegBlob, purpose) {
  const form = new FormData();
  form.append("file", jpegBlob, purpose === "PILL" ? "front.jpg" : "bag.jpg");
  form.append("purpose", purpose);
  const file = await request("/files/images", { method: "POST", body: form });
  return file.fileId;
}

export async function requestPillIdentification(jpegBlob) {
  const fileId = await uploadPhoto(jpegBlob, "PILL");
  return json("POST", "/pill-identification", { fileId });
}

export function getPillJob(jobId) {
  return request("/pill-identification/" + encodeURIComponent(jobId));
}

export async function requestBagRecognition(jpegBlob) {
  const fileId = await uploadPhoto(jpegBlob, "MEDICATION_BAG");
  return json("POST", "/recognition/medication-bags", { fileId });
}

export function getBagJob(jobId) {
  return request("/recognition/jobs/" + encodeURIComponent(jobId));
}

export function getMedication(itemSeq) {
  return request("/medications/" + encodeURIComponent(itemSeq));
}

/**
 * 작업이 끝날 때까지 조회한다 (앱의 JobPoller와 같다). isDone(job)이 참이면 그 job을 돌려준다.
 * signal로 취소할 수 있다. 시간이 넘으면 ApiError.
 */
export async function poll(fetchJob, isDone, firstDelayMs, timeoutMs, signal) {
  const started = Date.now();
  let delay = Math.max(500, firstDelayMs || 1500);
  for (;;) {
    await sleep(delay, signal);
    const job = await fetchJob();
    if (isDone(job)) {
      return job;
    }
    if (Date.now() - started > timeoutMs) {
      throw new ApiError("분석하는 데 시간이 너무 오래 걸려요. 잠시 뒤 다시 시도해 주세요.", 0);
    }
    delay = Math.min(delay + 500, 3000);
  }
}

function sleep(ms, signal) {
  return new Promise((resolve, reject) => {
    const timer = setTimeout(resolve, ms);
    if (signal) {
      signal.addEventListener("abort", () => {
        clearTimeout(timer);
        reject(new DOMException("취소", "AbortError"));
      }, { once: true });
    }
  });
}
