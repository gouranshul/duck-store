# Shortcuts. Everything also works with the plain commands shown in README.md.

.PHONY: up down reset test test-unit logs

up:            ## Start PostgreSQL and the backend (with demo data) on http://localhost:8080
	docker compose up --build -d

down:          ## Stop everything, keep the data
	docker compose down

reset:         ## Stop everything and delete the data
	docker compose down -v

logs:
	docker compose logs -f backend

test-unit:     ## Unit, invariant and architecture tests (no Docker needed)
	cd backend && mvn test

test:          ## All tests, including end-to-end tests against PostgreSQL in Docker
	cd backend && mvn verify
