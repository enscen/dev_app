import os
import time
from pathlib import Path

import cv2
import numpy as np
import requests
from dotenv import load_dotenv

BASE = Path(__file__).resolve().parent
load_dotenv(BASE / ".env")

RTSP_URL = os.getenv("RTSP_URL", "")
SERVER_URL = os.getenv("HS_SERVER_URL", "http://192.168.1.100:8000").rstrip("/")
TOKEN = os.getenv("HS_TOKEN", "")
MATCH_THRESHOLD = float(os.getenv("MATCH_THRESHOLD", "0.42"))
POST_UNKNOWN = os.getenv("POST_UNKNOWN", "false").lower() == "true"
COOLDOWN_S = float(os.getenv("COOLDOWN_S", "45"))
FRAME_INTERVAL = float(os.getenv("FRAME_INTERVAL", "1.0"))
DETECT_SCORE = float(os.getenv("DETECT_SCORE", "0.75"))

MODELS_DIR = BASE / "models"
GALLERY_DIR = BASE / "gallery"

DETECTOR_URL = "https://github.com/opencv/opencv_zoo/raw/main/models/face_detection_yunet/face_detection_yunet_2023mar.onnx"
RECOGNIZER_URL = "https://github.com/opencv/opencv_zoo/raw/main/models/face_recognition_sface/face_recognition_sface_2021dec.onnx"


def ensure_model(path: Path, url: str) -> None:
    if path.exists():
        return
    print(f"Đang tải model {path.name}...")
    path.parent.mkdir(parents=True, exist_ok=True)
    r = requests.get(url, timeout=120)
    r.raise_for_status()
    path.write_bytes(r.content)


def load_gallery(recognizer):
    GALLERY_DIR.mkdir(parents=True, exist_ok=True)
    entries = []
    for person_dir in sorted(GALLERY_DIR.iterdir()):
        if not person_dir.is_dir():
            continue
        feats = []
        for img_path in sorted(person_dir.glob("*.jpg")) + sorted(person_dir.glob("*.png")):
            img = cv2.imread(str(img_path))
            if img is None:
                continue
            h, w = img.shape[:2]
            detector = cv2.FaceDetectorYN.create(str(MODELS_DIR / "face_detection_yunet_2023mar.onnx"), "", (w, h), DETECT_SCORE)
            _, faces = detector.detect(img)
            if faces is None or len(faces) == 0:
                print(f"  [cảnh báo] không thấy mặt trong {img_path}")
                continue
            face = max(faces, key=lambda f: f[2] * f[3])
            aligned = recognizer.alignCrop(img, face)
            feats.append(recognizer.feature(aligned))
        if feats:
            entries.append((person_dir.name, feats))
            print(f"  gallery: {person_dir.name} ({len(feats)} ảnh)")
    return entries


def match_person(entries, recognizer, feature):
    best_name, best_score = None, -1.0
    for name, feats in entries:
        for f in feats:
            score = recognizer.match(feature, f, cv2.FaceRecognizerSF_FR_COSINE)
            if score > best_score:
                best_name, best_score = name, score
    if best_score >= MATCH_THRESHOLD:
        return best_name, best_score
    return None, best_score


def post_event(person, confidence):
    try:
        r = requests.post(
            f"{SERVER_URL}/api/events/face",
            params={"token": TOKEN},
            json={"person": person, "confidence": round(float(confidence), 3)},
            timeout=5,
        )
        r.raise_for_status()
        print(f"  -> đã gửi: {person} ({confidence:.2f})")
    except Exception as e:
        print(f"  [lỗi gửi] {e}")


def open_stream():
    cap = cv2.VideoCapture(RTSP_URL, cv2.CAP_FFMPEG)
    cap.set(cv2.CAP_PROP_BUFFERSIZE, 1)
    return cap


def main():
    if not RTSP_URL:
        raise SystemExit("Thiếu RTSP_URL trong .env")
    ensure_model(MODELS_DIR / "face_detection_yunet_2023mar.onnx", DETECTOR_URL)
    ensure_model(MODELS_DIR / "face_recognition_sface_2021dec.onnx", RECOGNIZER_URL)

    recognizer = cv2.FaceRecognizerSF.create(str(MODELS_DIR / "face_recognition_sface_2021dec.onnx"), "")
    print("Nạp thư viện khuôn mặt:")
    entries = load_gallery(recognizer)
    print(f"Tổng: {len(entries)} người")

    last_posted = {}
    last_unknown = 0.0
    last_process = 0.0
    detector = None

    while True:
        cap = open_stream()
        if not cap.isOpened():
            print(f"Không mở được RTSP: {RTSP_URL} - thử lại sau 5s")
            time.sleep(5)
            continue
        print("Đã kết nối camera, bắt đầu nhận diện...")
        while True:
            ok, frame = cap.read()
            if not ok:
                print("Mất luồng camera, kết nối lại...")
                break

            now = time.time()
            if now - last_process < FRAME_INTERVAL:
                continue
            last_process = now

            h, w = frame.shape[:2]
            if detector is None:
                detector = cv2.FaceDetectorYN.create(str(MODELS_DIR / "face_detection_yunet_2023mar.onnx"), "", (w, h), DETECT_SCORE)
            else:
                detector.setInputSize((w, h))

            _, faces = detector.detect(frame)
            if faces is None or len(faces) == 0:
                continue

            face = max(faces, key=lambda f: f[2] * f[3])
            aligned = recognizer.alignCrop(frame, face)
            feature = recognizer.feature(aligned)
            name, score = match_person(entries, recognizer, feature)

            if name:
                if now - last_posted.get(name, 0) >= COOLDOWN_S:
                    last_posted[name] = now
                    post_event(name, score)
            elif POST_UNKNOWN and now - last_unknown >= 120:
                last_unknown = now
                post_event("Người lạ", max(score, 0.0))

        cap.release()
        time.sleep(5)


if __name__ == "__main__":
    main()
