#!/bin/sh
# ==============================================================================
# STAR PLATFORM — Docker PostgreSQL 16 Least-Privilege & Forced RLS Bootstrap
# Runs automatically ONCE during clean volume initialization by postgres:16.
#
# Creates two distinct non-superuser roles using passwords injected from `.env`:
#   1. FLYWAY_USER (star_migrator): Owns database & public schema, runs Flyway.
#   2. DB_USERNAME (star_app):      NOSUPERUSER NOBYPASSRLS runtime role used by
#                                   Spring Boot so PostgreSQL Forced RLS strictly
#                                   isolates every school's tenant data.
# ==============================================================================
set -eu

DB_NAME="${POSTGRES_DB:-star_platform_db}"
MIGRATOR_ROLE="${FLYWAY_USER:-star_migrator}"
APP_ROLE="${DB_USERNAME:-star_app}"

if [ -z "${FLYWAY_PASSWORD:-}" ]; then
  echo "ERROR: FLYWAY_PASSWORD must be set in .env" >&2
  exit 1
fi
if [ -z "${DB_PASSWORD:-}" ]; then
  echo "ERROR: DB_PASSWORD must be set in .env" >&2
  exit 1
fi

echo "[STAR-DB-INIT] Bootstrapping roles '${MIGRATOR_ROLE}' and '${APP_ROLE}' on database '${DB_NAME}'..."

psql -v ON_ERROR_STOP=1 \
  --username "${POSTGRES_USER}" \
  --dbname "${DB_NAME}" \
  -v db_name="${DB_NAME}" \
  -v migrator_role="${MIGRATOR_ROLE}" \
  -v migrator_pwd="${FLYWAY_PASSWORD}" \
  -v app_role="${APP_ROLE}" \
  -v app_pwd="${DB_PASSWORD}" <<'EOSQL'
SELECT format(
    'CREATE ROLE %I WITH LOGIN PASSWORD %L NOSUPERUSER NOCREATEDB NOCREATEROLE',
    :'migrator_role', :'migrator_pwd'
)
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = :'migrator_role')\gexec

SELECT format(
    'ALTER ROLE %I WITH LOGIN PASSWORD %L NOSUPERUSER NOCREATEDB NOCREATEROLE',
    :'migrator_role', :'migrator_pwd'
)\gexec

SELECT format(
    'CREATE ROLE %I WITH LOGIN PASSWORD %L NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS',
    :'app_role', :'app_pwd'
)
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = :'app_role')\gexec

SELECT format(
    'ALTER ROLE %I WITH LOGIN PASSWORD %L NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS',
    :'app_role', :'app_pwd'
)\gexec

CREATE EXTENSION IF NOT EXISTS "pgcrypto";
CREATE EXTENSION IF NOT EXISTS "citext";

SELECT format('ALTER DATABASE %I OWNER TO %I', :'db_name', :'migrator_role')\gexec

REVOKE CREATE ON SCHEMA public FROM PUBLIC;
SELECT format('ALTER SCHEMA public OWNER TO %I', :'migrator_role')\gexec

SELECT format('GRANT CONNECT ON DATABASE %I TO %I', :'db_name', :'app_role')\gexec
SELECT format('GRANT USAGE ON SCHEMA public TO %I', :'app_role')\gexec

SELECT format(
    'ALTER DEFAULT PRIVILEGES FOR ROLE %I IN SCHEMA public GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO %I',
    :'migrator_role', :'app_role'
)\gexec

SELECT format(
    'ALTER DEFAULT PRIVILEGES FOR ROLE %I IN SCHEMA public GRANT USAGE, SELECT ON SEQUENCES TO %I',
    :'migrator_role', :'app_role'
)\gexec
EOSQL

echo "[STAR-DB-INIT] Least-privilege Forced RLS roles configured successfully."
