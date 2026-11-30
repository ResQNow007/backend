SHELL := /bin/sh
COMPOSE := docker compose --env-file infra/.env -f infra/compose.yaml

.PHONY: help up down build restart logs ps test config


tunnel:
	@echo "Setting up Cloudflare tunnel..."
	@cloudflared tunnel run tudum-api

tunel:
	@echo "Setting up Cloudflare tunnel using HTTP/2..."
	@cloudflared tunnel --protocol http2 run tudum-api

config:
	$(COMPOSE) config

build:
	$(COMPOSE) build

up:
	$(COMPOSE) up -d --build --wait

restart:
	$(COMPOSE) restart

ps:
	$(COMPOSE) ps

logs:
	$(COMPOSE) logs -f

test:
	cd services/auth-service && bash ./mvnw test
	cd services/incident-service && bash ../auth-service/mvnw -f pom.xml test
	cd services/geolocation-service && bash ../auth-service/mvnw -f pom.xml test

down:
	$(COMPOSE) down
