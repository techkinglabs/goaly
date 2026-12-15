# Goaly — Personal Progress Tracker

A single-user web application for tracking progress against personal goals
with changing targets: steps per week, minutes of cleaning, hours of sleep.
Goals have a target history, entries are logged daily, and progress is
shown per week, month and year.

![Goaly goal detail with progress chart](docs/screenshot.png)

![Activity mappings: ice skating counts toward physical activity](docs/screenshot-activity-configuration.png)

![Progress charts for several goals](docs/screenshot-charts.png)

## Features

- Goals with a mandatory initial target and a full target history — when a
  target changes, past periods keep the target that was effective then.
  A target can carry an explicit `validTo`: setting it ends the goal (or
  pauses it, when a later target follows). Adding a target relinks the
  previous one by default (`relinkPrevious`, null = true: an open-ended
  or overlapping previous target ends the day before); relinking never
  extends a previous target over an explicit pause gap, so editing a
  target that follows a pause cannot silently erase the pause. With
  `relinkPrevious: false` the previous explicit `validTo` is preserved
  and an open-ended or overlapping previous target is rejected instead
  of being shortened.
  Deleting a target leaves a gap instead of extending its neighbours.
  A goal shows as inactive when its manual flag is off or no target
  covers today, so an ended/paused goal reactivates by adding a target
  covering today. Entries logged during a pause are kept with a null
  target snapshot; percentages are not computed for them. If a target
  covering that period is added or edited in later, the null snapshot
  is healed with the now-effective target — null means "unknown", not
  zero. Editing an entry's value or note never rewrites its snapshot;
  moving the entry to another date recomputes it for the new date.
  Deleting a target does not null snapshots. Inserting a short target
  inside a longer one does not restore the longer target afterwards:
  after the inserted target's `validTo` the goal pauses until the user
  sets the next target (the form warns about this).
- Multiple daily entries per goal and day (morning walk + evening skating
  are two entries, summed by the chart).
- Priority: each goal is High, Medium or Low (verbal, not numeric).
  Existing goals and create requests that omit it default to Medium;
  on update an absent/null `priority` leaves the stored value
  unchanged (an old client cannot reset it), an explicit value
  replaces it, and an unknown value is rejected with 400. The goal
  list sorts High first, then Medium, then Low — by name within a
  level — inside whatever the active/inactive and tag filters leave
  visible; paused/inactive goals follow the same rule.
- Tags: a goal can carry several coloured tags at once (Health, Outdoor,
  Daily) — many-to-many, not a single group. Tag names are unique
  case-insensitively. The goal list filters by tag with OR semantics
  (a goal shows when it carries at least one selected tag). Tags are
  assigned through the goal create/update payloads: on update, an absent
  `tagIds` leaves tags unchanged, an empty list clears them, and a
  non-empty list replaces the whole set; unknown tag ids are rejected.
  Deleting a tag removes it from every goal but never deletes goals;
  deleting a goal removes its tag assignments.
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
  A mapping can carry a free-text `description`, e.g. how its
  coefficient was derived; null on update keeps it, blank clears it.
  Backfilling existing entries issues a few queries per entry, a
  conscious trade-off at single-user scale; batch-loading coefficients
  and projections would be the scaling path.
- Cumulative progress chart with ideal-path and target lines. The
  denominator is proportional per day: every day in the window
  contributes the daily equivalent of the target effective that day
  (DAY /1, WEEK /7, WORKWEEK /5 on Mon-Fri only, WEEKEND /2 on
  Sat-Sun only, MONTH over the actual days in that month, YEAR over
  the actual days in that year; pause days contribute 0). The backend
  returns this fixed `windowTargets` denominator and the frontend raw
  axis/target line use it, so percent and raw scales agree. Entries
  during a pause count toward raw sums but not toward percentages.
  In the all-goals "all" range each goal's denominator starts at its
  own first entry, so a later-starting goal is not penalised by an
  earlier goal. The ideal path is the accumulated daily-equivalent
  denominator through each date as a share of the window target.
  "This week" uses the same daily equivalents summed over Mon-Sun,
  and the weekly change compares Mon-today with Mon-the same weekday
  last week (absolute difference only when last week was zero).
- Server-side pagination, filtering and sorting of entries — the client
  only ever fetches the page it displays. Goal-list and weekly statistics
  come from aggregate endpoints, not from loading entry rows.
- Slovak number formatting, dark/light theme, mobile layout.
- No authentication by design: one user, meant for a home server or VPN.

## Design decisions

- **Target snapshot on entries.** Each entry stores the target effective on
  its date (null during a pause), so changing a target today does not
  rewrite yesterday's progress. The one exception is healing: a null
  snapshot is filled in when a target covering that date appears later,
  because null records missing information, not a measured zero.
  Editing value/note leaves the snapshot untouched (a typo fix does
  not change the target that applied); changing the entry date
  recomputes it. Deleting a target leaves snapshots alone.
- **Effective target by date.** Target history records carry `validFrom`
  and an optional `validTo`; the effective target for a date is the
  record covering it, and period equivalents (per day/week/month/year)
  are computed from it. A WORKWEEK target is the amount for Mon-Fri
  and a WEEKEND target the amount for Sat-Sun, so each is also its
  own weekly equivalent. Gaps between records are pauses with no
  effective target.
- **Aggregates in the database.** Totals, weekly sums and chart series are
  SQL aggregations (including a native `generate_series` chart query), not
  client-side reductions over all entries.
- **Local date semantics.** "Today" is the user's local date in a
  configurable time zone (`APP_TIME_ZONE`, default `Europe/Bratislava`),
  injected as a `Clock` so date logic is testable.
- **Validation at the boundary.** A goal without an initial target, a
  half-specified target, negative targets, targets with more than two
  decimal places, malformed JSON and overlong fields are all rejected
  with 400 instead of being silently dropped or surfacing as 500/409.
  The totals endpoint likewise requires `weekFrom` to be a Monday not
  in the future.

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
  required), `PUT /api/goals/{id}`, `DELETE /api/goals/{id}` — goal
  payloads accept `tagIds` and `priority`, responses include the
  goal's `tags` and `priority`
- `GET /api/tags`, `POST /api/tags`, `PUT/DELETE /api/tags/{id}` — tag
  management (`name`, hex `color`); duplicate names (any case) are 400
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
- `GET /api/chart/data` — cumulative chart series per goal and range,
  including the fixed per-goal `windowTargets` denominator

## Authentication

There is none, deliberately. Goaly is a single-user personal tracker;
goals and entries are not partitioned by user. Run it on a home server or
behind a VPN, not on the public internet.
