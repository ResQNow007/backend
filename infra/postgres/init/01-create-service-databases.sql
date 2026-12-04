SELECT 'CREATE DATABASE resqnow_auth'
WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = 'resqnow_auth')\gexec

SELECT 'CREATE DATABASE resqnow_incident'
WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = 'resqnow_incident')\gexec

SELECT 'CREATE DATABASE resqnow_geolocation'
WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = 'resqnow_geolocation')\gexec

SELECT 'CREATE DATABASE resqnow_notification'
WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = 'resqnow_notification')\gexec

\connect resqnow_incident
CREATE EXTENSION IF NOT EXISTS postgis;

\connect resqnow_geolocation
CREATE EXTENSION IF NOT EXISTS postgis;
