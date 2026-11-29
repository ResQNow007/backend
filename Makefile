SHELL := /bin/sh
COMPOSE := docker compose --env-file infra/.env -f infra/compose.yaml

.PHONY: help up down build restart logs ps test config

help:
	@echo "ResQNow backend commands:"
	@echo "  make config   Validate the Docker Compose configuration"
	@echo "  make build    Build all service images"
	@echo "  make up       Start all infrastructure and services"
	@echo "  make restart  Restart all containers"
	@echo "  make ps       Show container status"
	@echo "  make logs     Follow container logs"
	@echo "  make test     Run all service tests"
	@echo "  make down     Stop containers"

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
