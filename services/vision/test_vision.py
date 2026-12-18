import pytest
from fastapi.testclient import TestClient
from fastapi import HTTPException
from app import polygons, match, app


def test_matching():
    layout = polygons(
        '[{"slotId":1,"polygon":[[0,0],[0.5,0],[0.5,1],[0,1]]},'
        '{"slotId":2,"polygon":[[0.5,0],[1,0],[1,1],[0.5,1]]}]'
    )
    assert match(layout, [{"box": [0, 0, 0.45, 0.9], "confidence": 0.9}]) == {
        1: "OCCUPIED",
        2: "AVAILABLE",
    }
    assert match(layout, [{"box": [0.25, 0, 0.75, 1], "confidence": 0.9}]) == {
        1: "REVIEW",
        2: "REVIEW",
    }
    assert match(layout, [{"box": [0, 0, 0.45, 0.9], "confidence": 0.3}])[1] == "REVIEW"
    with pytest.raises(HTTPException):
        polygons('[{"slotId":1,"polygon":[[0,0],[1,1],[1,0],[0,1]]}]')


def test_bad_media(monkeypatch):
    monkeypatch.setenv("AI_KEY", "test")
    c = TestClient(app)
    assert (
        c.post(
            "/detect", headers={"X-AI-Key": "test"}, files={"file": ("bad.jpg", b"bad")}
        ).status_code
        == 415
    )
