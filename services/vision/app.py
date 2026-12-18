"""Private inference service. Coordinates are fractions of original frame size."""

import base64
import hmac
import os
import tempfile
import threading
from pathlib import Path

os.environ.setdefault("OPENCV_IO_MAX_IMAGE_PIXELS", "12000000")
import cv2
import numpy as np
from fastapi import Depends, FastAPI, File, Form, Header, HTTPException, UploadFile
from pydantic import BaseModel, Field, TypeAdapter, ValidationError
from shapely.geometry import Polygon, box


def auth(x_ai_key: str = Header()):
    if not hmac.compare_digest(x_ai_key, os.environ["AI_KEY"]):
        raise HTTPException(403, "Invalid service credential")


app = FastAPI(dependencies=[Depends(auth)])
MODEL = os.getenv("WEIGHTS", "yolo11n.pt")
model = None
lock = threading.Lock()
CLASSES = {2: "CAR", 3: "MOTORCYCLE", 5: "BUS", 7: "TRUCK"}


class Region(BaseModel):
    slotId: int = Field(gt=0)
    polygon: list[tuple[float, float]] = Field(min_length=3, max_length=16)


def polygons(raw: str):
    try:
        items = TypeAdapter(list[Region]).validate_json(raw)
        if len(items) > 100:
            raise ValueError()
        result = {}
        for item in items:
            p = Polygon(item.polygon)
            if (
                not p.is_valid
                or p.area < 0.0005
                or not box(0, 0, 1, 1).covers(p)
                or item.slotId in result
                or any(p.intersection(other).area > 1e-6 for other in result.values())
            ):
                raise ValueError()
            result[item.slotId] = p
        return result
    except (ValidationError, ValueError, TypeError):
        raise HTTPException(
            422, "Provide distinct, simple, non-overlapping slot polygons"
        )


@app.post("/regions")
def check_regions(items: list[Region]):
    return {"count": len(polygons(TypeAdapter(list[Region]).dump_json(items).decode()))}


def match(regions, detections):
    # Ambiguous matches must never be interpreted as free spaces.
    states = {k: "AVAILABLE" for k in regions}
    for det in detections:
        rect = box(*det["box"])
        scores = []
        for key, poly in regions.items():
            overlap = rect.intersection(poly).area
            if overlap:
                scores.append((overlap / (rect.area + poly.area - overlap), key))
        scores.sort(reverse=True)
        if not scores:
            continue
        best, slot = scores[0]
        ambiguous = (
            best < 0.25
            or det["confidence"] < 0.55
            or (len(scores) > 1 and best - scores[1][0] < 0.10)
        )
        for score, k in scores:
            if ambiguous or k != slot or states[k] != "AVAILABLE":
                states[k] = "REVIEW"
            else:
                states[k] = "OCCUPIED"
    return states


def frames(data):
    if data.startswith((b"\xff\xd8\xff", b"\x89PNG\r\n\x1a\n")):
        frame = cv2.imdecode(np.frombuffer(data, np.uint8), cv2.IMREAD_COLOR)
        if frame is None or frame.shape[0] * frame.shape[1] > 12_000_000:
            raise HTTPException(422, "Invalid image")
        yield frame
        return
    if data[4:8] != b"ftyp":
        raise HTTPException(415, "Expected a JPEG, PNG or MP4")
    with tempfile.TemporaryDirectory() as folder:
        path = Path(folder) / "input.mp4"
        path.write_bytes(data)
        cap = cv2.VideoCapture(str(path))
        try:
            fps, n = cap.get(cv2.CAP_PROP_FPS), int(cap.get(cv2.CAP_PROP_FRAME_COUNT))
            pixels = cap.get(cv2.CAP_PROP_FRAME_HEIGHT) * cap.get(
                cv2.CAP_PROP_FRAME_WIDTH
            )
            if not (
                1 <= fps <= 120 and 1 <= n <= fps * 30 and 0 < pixels <= 3840 * 2160
            ):
                raise HTTPException(422, "Use an MP4 up to 30 seconds and 4K")
            for index in np.linspace(0, n - 1, min(6, n), dtype=int):
                if not cap.set(cv2.CAP_PROP_POS_FRAMES, int(index)):
                    raise HTTPException(422, "Cannot sample the video")
                ok, frame = cap.read()
                if not ok:
                    raise HTTPException(422, "Unreadable video")
                yield frame
        finally:
            cap.release()


def infer(frame):
    global model
    if model is None:
        from ultralytics import YOLO

        model = YOLO(MODEL)
    result = model.predict(
        frame, classes=list(CLASSES), conf=0.25, max_det=100, verbose=False
    )[0]
    return [
        {
            "vehicleType": CLASSES[int(cls)],
            "confidence": round(float(conf), 5),
            "box": [max(0, min(1, float(v))) for v in bounds],
        }
        for cls, conf, bounds in zip(
            result.boxes.cls, result.boxes.conf, result.boxes.xyxyn
        )
    ]


@app.get("/health")
def health():
    return {
        "status": "ready"
        if model is not None or Path(MODEL).is_file()
        else "weights missing"
    }


@app.post("/detect")
def detect(file: UploadFile = File(), regions: str = Form("[]")):
    layout = polygons(regions)
    raw = file.file.read(15 * 1024 * 1024 + 1)
    if len(raw) > 15 * 1024 * 1024:
        raise HTTPException(413, "Upload too large")
    if not lock.acquire(blocking=False):
        raise HTTPException(503, "Inference already in progress")
    try:
        samples = []
        for frame in frames(raw):
            detections = infer(frame)
            states = match(layout, detections)
            if frame.std() < 8 or frame.mean() < 15:
                states = dict.fromkeys(layout, "REVIEW")
            samples.append({"vehicles": detections, "states": states})
        h, w = frame.shape[:2]
        ratio = min(1, 960 / max(h, w))
        preview = cv2.resize(frame, (max(1, int(w * ratio)), max(1, int(h * ratio))))
        ok, jpeg = cv2.imencode(".jpg", preview, [cv2.IMWRITE_JPEG_QUALITY, 80])
        if not ok:
            raise HTTPException(422, "Cannot create preview")
        return {
            "model": Path(MODEL).name,
            "samples": samples,
            "totalVehicles": len(detections),
            "detectedVehicles": detections,
            "preview": base64.b64encode(jpeg).decode(),
        }
    except (cv2.error, ValueError):
        raise HTTPException(422, "Invalid media")
    finally:
        lock.release()
