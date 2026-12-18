from fastapi.testclient import TestClient
import pytest
from train import train, synthetic
from app import app, load


def test_time_gaps(tmp_path):
    with pytest.raises(ValueError):
        train(synthetic().drop(index=12), "test", tmp_path)


def test_prediction(tmp_path, monkeypatch):
    monkeypatch.setenv("MODEL_DIR", str(tmp_path))
    monkeypatch.setenv("AI_KEY", "test")
    load.cache_clear()
    report = train(synthetic(), "synthetic demo", tmp_path)
    assert len(report["validation"]) == 4 and report["test"]["mae"] >= 0
    client = TestClient(app)
    headers = {"X-AI-Key": "test"}
    data = {
        "locationId": 2,
        "capacity": 50,
        "occupied": 17,
        "issued": "2026-04-07T23:00:00+05:30",
    }
    response = client.post("/predict", json=data, headers=headers)
    assert (
        response.status_code == 200 and 0 <= response.json()["predictedVehicles"] <= 50
    )
    assert response.json()["target"] == "2026-04-08T00:00:00+05:30"
    data["occupied"] = 55
    assert client.post("/predict", json=data, headers=headers).status_code == 422
    assert client.get("/metrics", headers={"X-AI-Key": "wrong"}).status_code == 403
