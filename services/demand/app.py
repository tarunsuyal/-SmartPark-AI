import hmac
import json
import os
from datetime import timedelta
from functools import lru_cache
from pathlib import Path
import joblib
import pandas as pd
from fastapi import FastAPI, Depends, Header, HTTPException
from pydantic import BaseModel, Field, AwareDatetime
from train import features


def auth(x_ai_key: str = Header()):
    if not hmac.compare_digest(x_ai_key, os.environ["AI_KEY"]):
        raise HTTPException(403, "Invalid service credential")


app = FastAPI(dependencies=[Depends(auth)])


@lru_cache
def load():
    path = Path(os.getenv("MODEL_DIR", "artifacts"))
    if not (path / "metrics.json").is_file():
        raise HTTPException(503, "Train a model first")
    # Only load artifacts created by the trusted training job.
    return joblib.load(path / "model.joblib"), json.loads(
        (path / "metrics.json").read_text()
    )


class Input(BaseModel):
    locationId: int = Field(gt=0)
    capacity: int = Field(gt=0)
    occupied: int = Field(ge=0)
    issued: AwareDatetime


@app.get("/metrics")
def metrics():
    return load()[1]


@app.post("/predict")
def predict(req: Input):
    if req.occupied > req.capacity:
        raise HTTPException(422, "Counts exceed capacity")
    model, report = load()
    target = req.issued + timedelta(hours=1)
    ratio = req.occupied / req.capacity
    x = features(pd.Timestamp(target), ratio)
    estimate = ratio if model is None else float(model.predict([x])[0])
    count = max(0, min(round(estimate * req.capacity), req.capacity))
    return {
        "locationId": req.locationId,
        "target": target.isoformat(),
        "predictedVehicles": count,
        "version": report["version"],
        "source": report["source"],
    }
