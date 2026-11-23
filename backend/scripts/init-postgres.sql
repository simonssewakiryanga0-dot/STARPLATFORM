-- ============================================================================
-- STAR PLATFORM — PostgreSQL Database & Least-Privilege Role Bootstrap Script
-- Run this ONCE as the PostgreSQL superuser (`postgres`):
--   psql -U postgres -f backend/scripts/init-postgres.sql
--
-- WHY TWO ROLES?
-- PostgreSQL Row-Level Security (RLS) is bypassed by superusers and table
-- owners. Therefore:
--   1. `star_migrator` owns the schema & runs Flyway migrations.
--   2. `star_app` is a restricted runtime role (NOSUPERUSER NOBYPASSRLS) used
--      by Spring Boot so RLS policies strictly isolate every school's data.
-- ============================================================================

-- 1. Create schema owner / Flyway migration role
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'star_migrator') THEN
        CREATE ROLE star_migrator WITH LOGIN PASSWORD 'change_me_star_migrator_password' NOSUPERUSER NOCREATEDB NOCREATEROLE;
    END IF;
END
$$;

-- 2. Create restricted runtime application role (NEVER superuser, NEVER bypass RLS)
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'star_app') THEN
        CREATE ROLE star_app WITH LOGIN PASSWORD 'change_me_star_app_password' NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS;
    END IF;
END
$$;

-- 3. Create the central STAR PLATFORM database owned by star_migrator
SELECT 'CREATE DATABASE star_platform_db OWNER star_migrator ENCODING ''UTF8'''
WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = 'star_platform_db')\gexec

-- 4. Connect to star_platform_db and configure extensions & privileges
\connect star_platform_db

CREATE EXTENSION IF NOT EXISTS "pgcrypto";
CREATE EXTENSION IF NOT EXISTS "citext";

-- Revoke overly broad public schema privileges
REVOKE CREATE ON SCHEMA public FROM PUBLIC;

-- Grant schema ownership to migrator
ALTER SCHEMA public OWNER TO star_migrator;

-- Grant minimal usage to runtime application role
GRANT CONNECT ON DATABASE star_platform_db TO star_app;
GRANT USAGE ON SCHEMA public TO star_app;

-- Automatically grant DML permissions on future tables created by star_migrator
ALTER DEFAULT PRIVILEGES FOR ROLE star_migrator IN SCHEMA public
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO star_app;

ALTER DEFAULT PRIVILEGES FOR ROLE star_migrator IN SCHEMA public
    GRANT USAGE, SELECT ON SEQUENCES TO star_app;
