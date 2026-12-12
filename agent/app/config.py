from functools import lru_cache

from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    """运行时配置，全部来自环境变量，前缀统一为 AGENT_。"""

    model_config = SettingsConfigDict(env_prefix="AGENT_", env_file=".env", extra="ignore")

    app_name: str = "approval-agent"
    environment: str = "local"
    log_level: str = "INFO"

    # 调用 Java 主服务（业务数据只由 Java 写，Agent 只读接口 + 回写结论）
    java_base_url: str = "http://127.0.0.1:8080"
    java_service_token: str = ""
    java_timeout_seconds: float = 10.0

    # 模型侧配置，具体供应商后续再定
    llm_provider: str = "stub"
    llm_model: str = ""

    host: str = "127.0.0.1"
    port: int = 8000


@lru_cache
def get_settings() -> Settings:
    return Settings()


settings = get_settings()
