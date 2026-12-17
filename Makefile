# Shortcuts. Everything also works with the plain commands shown in README.md.

.PHONY: up down reset test test-unit test-ui test-ui-e2e fuzz logs

up:            ## Start PostgreSQL, the backend (:8080, demo data) and the UI (http://localhost:3000)
	docker compose up --build -d

down:          ## Stop everything, keep the data
	docker compose down

reset:         ## Stop everything and delete the data
	docker compose down -v

logs:
	docker compose logs -f backend

test-unit:     ## Unit, invariant and architecture tests (no Docker needed)
	cd backend && mvn test

test:          ## All backend tests, including end-to-end tests against PostgreSQL in Docker
	cd backend && mvn verify

test-ui:       ## Frontend unit and component tests
	cd frontend && npm ci && npm test

test-ui-e2e:   ## Browser tests against the running stack (run `make up` first)
	cd frontend && npx playwright install chromium && npm run test:e2e

fuzz:          ## Randomised API test against the running stack (run `make up` first)
	python3 load-test/api_fuzz.py --ops 4000
