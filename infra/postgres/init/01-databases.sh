#!/bin/bash
# Runs once, when the Postgres volume is first created.
# One database and one user per service, so Postgres itself stops a service from reading another service's tables.
# Passwords come from the environment (staging keeps them in ~/hatch/.env). The defaults are for local development only.
set -e

create_database() {
    psql --set ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname postgres --set name="$1" --set password="$2" <<'SQL'
CREATE USER :"name" WITH PASSWORD :'password';
CREATE DATABASE :"name" OWNER :"name";
REVOKE ALL ON DATABASE :"name" FROM PUBLIC;
SQL
}

create_database platform "${PLATFORM_DB_PASSWORD:-platform}"
create_database connector "${CONNECTOR_DB_PASSWORD:-connector}"
create_database engine "${ENGINE_DB_PASSWORD:-engine}"
create_database inbox "${INBOX_DB_PASSWORD:-inbox}"
