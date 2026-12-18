#!/bin/sh
set -eu
cd "$(dirname "$0")"
if [ -f .env ]; then echo "Using existing .env"; exit 0; fi
umask 077
command -v openssl >/dev/null || { echo "Install openssl first"; exit 1; }
{
  echo 'ADMIN_EMAIL=admin@example.com'
  for name in ADMIN_PASSWORD DB_PASSWORD MYSQL_ROOT_PASSWORD AI_KEY; do
    value=$(openssl rand -hex 24)
    printf '%s=%s\n' "$name" "$value"
  done
  echo 'WEB_PORT=3000'
} >.env
echo 'Created .env. Read ADMIN_EMAIL and ADMIN_PASSWORD there. Keep this file private.'
