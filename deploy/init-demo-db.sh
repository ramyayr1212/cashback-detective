#!/bin/sh
(
set -eu

app_password=$(cat /run/secrets/demo_app_password)
if [ "${#app_password}" -lt 24 ] || [ "$app_password" = "$POSTGRES_PASSWORD" ]; then
    printf '%s\n' 'Use separate demo app and database administrator secrets of at least 24 characters.' >&2
    exit 1
fi

CASHBACK_INIT_APP_PASSWORD="$app_password" psql --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" \
    --no-psqlrc --quiet --set ON_ERROR_STOP=1 <<'SQL'
\getenv app_password CASHBACK_INIT_APP_PASSWORD
BEGIN;
CREATE ROLE cashback_demo_app LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION PASSWORD :'app_password';
REVOKE ALL ON DATABASE cashback_demo FROM PUBLIC;
GRANT CONNECT ON DATABASE cashback_demo TO cashback_demo_app;
REVOKE ALL ON SCHEMA public FROM PUBLIC;
CREATE SCHEMA demo_competition AUTHORIZATION cashback_demo_app;
COMMIT;
SQL
)
