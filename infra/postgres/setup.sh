#!/bin/bash
# Runs in the one-shot postgres-setup container on every `docker compose up`, after Postgres is healthy.
# One database and one user per service (plus Keycloak), so Postgres itself stops a service from reading another's tables.
# Safe to run again: it only creates what's missing and re-applies passwords from the environment.
# Passwords come from the environment (staging keeps them in ~/hatch/.env). The defaults are for local development only.
set -e

ensure_database() {
    psql --set ON_ERROR_STOP=1 --dbname postgres --set name="$1" --set password="$2" <<'SQL'
SELECT format('CREATE ROLE %I LOGIN', :'name') WHERE NOT EXISTS (SELECT FROM pg_roles WHERE rolname = :'name') \gexec
ALTER ROLE :"name" WITH LOGIN PASSWORD :'password';
SELECT format('CREATE DATABASE %I OWNER %I', :'name', :'name') WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = :'name') \gexec
REVOKE ALL ON DATABASE :"name" FROM PUBLIC;
SQL
    echo "database $1 ready"
}

ensure_database platform "${PLATFORM_DB_PASSWORD:-platform}"
ensure_database connector "${CONNECTOR_DB_PASSWORD:-connector}"
ensure_database engine "${ENGINE_DB_PASSWORD:-engine}"
ensure_database inbox "${INBOX_DB_PASSWORD:-inbox}"
ensure_database keycloak "${KEYCLOAK_DB_PASSWORD:-keycloak}"
