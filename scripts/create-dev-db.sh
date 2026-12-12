#!/usr/bin/env bash
# 在虚拟机上创建本地开发库（只需执行一次）
set -euo pipefail

APP_DB=approval_dev
APP_USER=approval_dev
APP_PASSWORD=approval_dev

sudo -u postgres psql -v ON_ERROR_STOP=1 <<SQL
DO \$\$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = '${APP_USER}') THEN
    CREATE ROLE ${APP_USER} LOGIN PASSWORD '${APP_PASSWORD}';
  ELSE
    ALTER ROLE ${APP_USER} WITH LOGIN PASSWORD '${APP_PASSWORD}';
  END IF;
END
\$\$;
SQL

if ! sudo -u postgres psql -tAc "SELECT 1 FROM pg_database WHERE datname='${APP_DB}'" | grep -q 1; then
  sudo -u postgres createdb -O ${APP_USER} ${APP_DB}
fi
sudo -u postgres psql -d ${APP_DB} -v ON_ERROR_STOP=1 -c "GRANT ALL ON SCHEMA public TO ${APP_USER};"

echo -n "验证登录: "
PGPASSWORD="${APP_PASSWORD}" psql -h 127.0.0.1 -U ${APP_USER} -d ${APP_DB} -tAc "select current_user||'@'||current_database()"
