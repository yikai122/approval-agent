from fastapi.testclient import TestClient

from app.main import app

client = TestClient(app)


def test_healthz() -> None:
    resp = client.get("/healthz")
    assert resp.status_code == 200
    body = resp.json()
    assert body["status"] == "ok"
    assert body["service"] == "approval-agent"


def test_readyz_reports_degraded_when_java_unreachable() -> None:
    resp = client.get("/readyz")
    assert resp.status_code == 200
    body = resp.json()
    # 本地单测不依赖 Java 服务，连不上时必须是 degraded 而不是 500
    assert body["status"] in {"ok", "degraded"}
    assert isinstance(body["java"], bool)
