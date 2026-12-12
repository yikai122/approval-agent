import logging

from fastapi import FastAPI

from app.config import settings

logging.basicConfig(level=settings.log_level)
logger = logging.getLogger(__name__)

app = FastAPI(title=settings.app_name, version="0.1.0")


@app.get("/healthz")
def healthz() -> dict[str, str]:
    """存活探针，部署时由 systemd / Nginx 检查。"""
    return {"status": "ok", "service": settings.app_name, "env": settings.environment}


@app.get("/readyz")
async def readyz() -> dict[str, object]:
    """就绪探针：确认能否连上 Java 主服务。"""
    import httpx

    java_ok = False
    detail = ""
    try:
        async with httpx.AsyncClient(timeout=settings.java_timeout_seconds) as client:
            resp = await client.get(f"{settings.java_base_url.rstrip('/')}/actuator/health")
            java_ok = resp.status_code == 200
            detail = resp.text[:200]
    except Exception as exc:  # noqa: BLE001
        detail = f"{type(exc).__name__}: {exc}"

    return {"status": "ok" if java_ok else "degraded", "java": java_ok, "detail": detail}
