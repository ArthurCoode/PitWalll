# Pit Wall

Real-time race telemetry dashboard, inspired by the engineers' wall in the pit lane. Live standings, an animated track map and strategy insights (pace, tyre degradation, pit windows), with a replay mode that plays back any race from 2023 onwards as if it were live.

> **Status:** Phase 0 (foundation). The full showcase README comes in Phase 9.
> Design document (in Portuguese): [`docs/plano.md`](docs/plano.md).

## Stack

Java 25 · Spring Boot 4 · Redis Streams · TimescaleDB · WebSocket · Next.js · TypeScript · Tailwind · Docker Compose

## Running locally

Requirements: Docker, JDK 25, Node.js.

```bash
docker compose up -d                        # TimescaleDB (5442) + Redis (6389)
cd backend && ./mvnw spring-boot:run        # http://localhost:8090/actuator/health
cd frontend && npm install && npm run dev   # http://localhost:3001
```

Tests: `cd backend && ./mvnw verify` (uses Testcontainers, Docker required).

---

*Unofficial project. Not affiliated with Formula 1, the FIA or their companies. Race data provided by [OpenF1](https://openf1.org).*
