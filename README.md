# Goaly — Personal Progress Tracker

A single-user web application for tracking progress against personal goals
with changing targets: steps per week, minutes of cleaning, hours of sleep.
Goals have a target history, entries are logged daily, and progress is
shown per week, month and year.

<!-- TODO: add a screenshot at docs/screenshot.png and uncomment the line below.
![Goaly](docs/screenshot.png)
-->

## Features

- Goals with a mandatory initial target and a full target history — when a
  target changes, past periods keep the target that was effective then.
- Multiple daily entries per goal and day (morning walk + evening skating
  are two entries, summed by the chart).
- Activity mappings: entries of a source goal (Ice Skating) automatically
  count toward an aggregate target goal (Physical Activity) through a
  generated, linked entry: the source entry's value (in the source
  goal's unit) times a coefficient that has history; a second metric
  lives only in the entry note. One aggregate
  target per source, no chaining; generated entries are edited through
  their source entry, never directly. Counting can be switched off per
  entry (`countTowardTarget: false`); the opt-out is stored on the
  entry, so backfilling or re-enabling a mapping never resurrects it.
  Disabling a mapping (`enabled: false`) stops new projections but
  keeps existing generated entries, and they keep syncing when their
  source entry is edited — disabling must not erase history. Deleting
  the mapping removes its generated entries; source entries remain.
  Backfilling existing entries issues a few queries per entry, a
  conscious trade-off at single-user scale; batch-loading coefficients
  and projections would be the scaling path.
- Cumulative progress chart with ideal-path and target lines; the
  denominator is fixed per period, so the percentage never falls.
- Server-side pagination, filtering and sorting of entries — the client
  only ever fetches the page it displays. Goal-list and weekly statistics
  come from aggregate endpoints, not from loading entry rows.
- Slovak number formatting, dark/light theme, mobile layout.
- No authentication by design: one user, meant for a home server or VPN.

## Design decisions

- **Target snapshot on entries.** Each entry stores the target effective on
  its date, so changing a target today does not rewrite yesterday's
  progress.
- **Effective target by date.** Target history records carry `validFrom`;
  the effective target for a date is derived from the history, and period
  equivalents (per day/week/month/year) are computed from it.
- **Aggregates in the database.** Totals, weekly sums and chart series are
  SQL aggregations (including a native `generate_series` chart query), not
  client-side reductions over all entries.
- **Local date semantics.** "Today" is the user's local date in a
  configurable time zone (`APP_TIME_ZONE`, default `Europe/Bratislava`),
  injected as a `Clock` so date logic is testable.
- **Validation at the boundary.** A goal without an initial target, a
  half-specified target, negative targets, malformed JSON and overlong
  fields are all rejected with 400 instead of being silently dropped or
  surfacing as 500/409.

## Tech stack

- Backend: Java 25, Spring Boot 4.1.1, Spring Data JPA, PostgreSQL,
  Flyway migrations, Bean Validation, Actuator (health only)
- Frontend: React 19, TypeScript, Tailwind CSS 4, TanStack Query, Zod,
  Recharts
- Tests: JUnit + Testcontainers (real PostgreSQL) on the backend,
  Vitest on the frontend
- Delivery: Docker Compose, GitHub Actions (tests + images to GHCR)

## Getting started

Prerequisites: Docker with Compose v2.

### Option A — internal PostgreSQL

```bash
docker compose up --build
```

PostgreSQL runs as part of the stack with a named volume. Defaults:
database `goaly_db`, user `goaly_user`, password `goaly_password`,
port `5432`. Change them in `.env` (see `.env.example`) before exposing
anything beyond your own machine.

### Option B — external PostgreSQL

Configure the connection in `.env`:

```env
DB_URL=jdbc:postgresql://host.docker.internal:5432/goaly_db
DB_USER=your_user
DB_PASSWORD=your_password
```

Then:

```bash
docker compose -f docker-compose.external-db.yml up --build
```

`.env` is gitignored. See `.env.example` for all options, including
`APP_TIME_ZONE` and CORS origins.

### Access

- Frontend: `http://localhost:3002`
- Backend API: `http://localhost:3002/api` (proxied by the frontend; the
  backend port 8080 is not published to the host)
- Health: `/actuator/health` inside the backend container, used by the
  Docker healthcheck; no other Actuator endpoints are exposed

`./run.sh` builds and starts the stack and waits until it is healthy.

## Development

Backend (needs JDK 25 and a reachable PostgreSQL, see `.env.example`):

```bash
cd backend
mvn test          # unit + Testcontainers integration tests (needs Docker)
mvn spring-boot:run
```

Frontend:

```bash
cd frontend
npm ci
npm test
npm run dev
```

## API overview

- `GET /api/goals`, `POST /api/goals` (initial target value and period are
  required), `PUT /api/goals/{id}`, `DELETE /api/goals/{id}`
- `POST /api/goals/{id}/target`, `PUT/DELETE /api/goals/{id}/target/{historyId}`
- `GET /api/entries?page&size&goalId&dateFrom&dateTo&sortField&sortDirection`
  — one page of entries with `totalElements`/`totalPages`
- `GET /api/entries/totals?weekFrom=` — all-time and current-week sums per goal
- `GET /api/entries/summary?goalId&from&to` — sum for one goal and range
- `POST /api/entries`, `PUT /api/entries/{id}`, `DELETE /api/entries/{id}`
  — entries may carry `countTowardTarget`;
  responses include the persisted `countTowardTarget` choice plus
  `generated`, `sourceEntryId` and `activityMappingId`
- `GET /api/activity-mappings`, `POST /api/activity-mappings`,
  `PUT/DELETE /api/activity-mappings/{id}` — activity configuration:
  `sourceGoalId`, `targetGoalId`, `coefficient`, `validFrom`,
  `enabled`, `applyToExisting`; responses report the latest coefficient
  and `generatedCount`
- `GET /api/chart/data` — cumulative chart series per goal and range

## Authentication

There is none, deliberately. Goaly is a single-user personal tracker;
goals and entries are not partitioned by user. Run it on a home server or
behind a VPN, not on the public internet.
