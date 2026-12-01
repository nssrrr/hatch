-- Runs once, when the Postgres volume is first created. Local development only: these passwords are not secrets.
-- One database and one user per service, so Postgres itself stops a service from reading another service's tables.

CREATE USER platform WITH PASSWORD 'platform';
CREATE DATABASE platform OWNER platform;
REVOKE ALL ON DATABASE platform FROM PUBLIC;

CREATE USER connector WITH PASSWORD 'connector';
CREATE DATABASE connector OWNER connector;
REVOKE ALL ON DATABASE connector FROM PUBLIC;

CREATE USER engine WITH PASSWORD 'engine';
CREATE DATABASE engine OWNER engine;
REVOKE ALL ON DATABASE engine FROM PUBLIC;

CREATE USER inbox WITH PASSWORD 'inbox';
CREATE DATABASE inbox OWNER inbox;
REVOKE ALL ON DATABASE inbox FROM PUBLIC;
