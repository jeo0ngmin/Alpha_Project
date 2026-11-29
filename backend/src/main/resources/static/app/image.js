// 사진을 서버에 보내기 전에 줄인다 (앱의 ImageCompressor와 같다: 회전 정보 반영, 긴 변 1600px, JPEG).
// 사진은 이 기기 안에서만 다루고 저장하거나 기록하지 않는다.

const MAX_SIDE = 1600;
const QUALITY = 0.9;

export async function toUploadJpeg(file) {
  let source;
  try {
    // 휴대폰 사진의 회전 정보(EXIF)를 반영해 바로 세운다
    source = await createImageBitmap(file, { imageOrientation: "from-image" });
  } catch (e) {
    source = await loadImage(file);
  }
  const width = source.width;
  const height = source.height;
  const scale = Math.min(1, MAX_SIDE / Math.max(width, height));
  const canvas = document.createElement("canvas");
  canvas.width = Math.round(width * scale);
  canvas.height = Math.round(height * scale);
  canvas.getContext("2d").drawImage(source, 0, 0, canvas.width, canvas.height);
  if (source.close) {
    source.close();
  }
  return new Promise((resolve, reject) => {
    canvas.toBlob((blob) => (blob ? resolve(blob) : reject(new Error("사진 변환 실패"))), "image/jpeg", QUALITY);
  });
}

function loadImage(file) {
  return new Promise((resolve, reject) => {
    const url = URL.createObjectURL(file);
    const img = new Image();
    img.onload = () => {
      URL.revokeObjectURL(url);
      resolve(img);
    };
    img.onerror = () => {
      URL.revokeObjectURL(url);
      reject(new Error("사진을 열 수 없음"));
    };
    img.src = url;
  });
}
