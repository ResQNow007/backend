SELECT 'CREATE DATABASE resqnow_auth'
WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = 'resqnow_auth')\gexec

SELECT 'CREATE DATABASE resqnow_incident'
WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = 'resqnow_incident')\gexec

SELECT 'CREATE DATABASE resqnow_geolocation'
WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = 'resqnow_geolocation')\gexec
