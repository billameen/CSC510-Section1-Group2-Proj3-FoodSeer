# FoodSeer: Setup Guide

There are two ways to run FoodSeer. [Docker](#quick-start-docker) needs only
Docker installed and starts everything with one command.
[Manual setup](#manual-setup) runs each piece on your machine, which is
handier while developing one part.

## 📑 Table of Contents

- [Quick start (Docker)](#quick-start-docker)
- [Manual setup](#manual-setup)
  - [Prerequisites](#prerequisites)
  - [1. Create your .env file](#1-create-your-env-file)
  - [2. Start MySQL](#2-start-mysql)
  - [3. Set up Ollama](#3-set-up-ollama)
  - [4. Run the backend](#4-run-the-backend)
  - [5. Run the frontend](#5-run-the-frontend)
- [Configuration](#configuration)
- [Database migrations](#database-migrations)
- [Demo data (Command Center)](#demo-data-command-center)
- [Using the application](#using-the-application)
- [API endpoints](#api-endpoints)
- [Testing](#testing)
- [Troubleshooting](#troubleshooting)
- [Getting help](#getting-help)

## Quick start (Docker)

You need [Docker](https://docs.docker.com/get-docker/) with Compose v2 (Docker
Desktop includes both). Ports 3000 and 8080 must be free.

```bash
git clone https://github.com/billameen/CSC510-Section1-Group2-Proj3-FoodSeer.git
cd CSC510-Section1-Group2-Proj3-FoodSeer
cp .env.example .env
```

Open `.env` and set the two required values:

- `APP_JWT_SECRET`: paste the output of `openssl rand -hex 32`
- `FOODSEER_ADMIN_PASSWORD`: any password for the `admin` account

Then start everything:

```bash
docker compose up --build
```

Open http://localhost:3000 and log in as `admin` with your
`FOODSEER_ADMIN_PASSWORD`, or register a customer. The menu is seeded on
first start.

**How long it takes.** Measured on November 29, 2026, on a MacBook with 10
CPU cores and 8 GB for Docker, with nothing cached (no images, no build cache,
no volumes):

| Milestone | Time after `docker compose up --build` |
| :- | -: |
| App loads at http://localhost:3000 | 2 min 39 s |
| Admin can log in, menu seeded | 2 min 50 s |
| Chatbot answers (after the ~1 GB model download) | 3 min 24 s |
| Later starts (`docker compose up`, everything cached) | 12 s |

Most of the first run is downloading images and dependencies, so it depends
on your connection. The first chat answer is slower than later ones because
the model is loaded on first use, and in Docker it runs on the CPU.

**What runs:**

| Service | What it is | Reachable at |
| :- | :- | :- |
| `frontend` | The React app, built and served by nginx | http://localhost:3000 |
| `backend` | The Spring Boot API | http://localhost:8080 |
| `mysql` | MySQL 8.4; waits until healthy before the backend starts | Inside Docker only |
| `ollama` | The model server for the AI assistant | Inside Docker only |
| `ollama-pull` | One-shot job that downloads `FOODSEER_OLLAMA_MODEL`, then exits | |

MySQL and Ollama are not published to your machine, so they don't clash with
a MySQL or Ollama you already run. The backend doesn't wait for the model:
until the download finishes, the chat page says the assistant is unavailable
and everything else works.

**Everyday commands:**

```bash
docker compose up --build      # rebuild after changing code, then start
docker compose up -d           # start in the background
docker compose logs -f backend # follow one service's logs
docker compose down            # stop; data is kept in named volumes
docker compose down -v         # stop and delete the data (database, model, fitness files)
```

## Manual setup

### Prerequisites

- [Java JDK 21](https://adoptium.net/) and [Maven](https://maven.apache.org/download.cgi) 3.9 or newer
- [Node.js](https://nodejs.org/) 20 or newer (includes npm)
- [MySQL](https://dev.mysql.com/downloads/mysql/) 8.0 or newer
- [Ollama](https://ollama.com/download), for the AI assistant
- Git
- Google Chrome, only for the Selenium tests

Every library, its version, and its license are listed in
[THIRD_PARTY_LIBRARIES.md](THIRD_PARTY_LIBRARIES.md).

### 1. Create your .env file

All local settings and secrets live in one file, `.env` at the repo root. It
is gitignored, so it never gets committed. From the repo root:

```bash
cp .env.example .env
```

Then open `.env` and fill in:

- `APP_JWT_SECRET`: signs login tokens. Generate one with `openssl rand -hex 32`.
  The backend refuses to start without it.
- `FOODSEER_ADMIN_PASSWORD`: the password for the `admin` account, which is
  created on first start. It is only used when no `admin` account exists yet,
  and it is never printed in the logs. If an admin already exists, its
  password is left alone.
- `SPRING_DATASOURCE_PASSWORD`: your MySQL password, if it has one.

Everything else has a working default; see [Configuration](#configuration).

### 2. Start MySQL

Make sure MySQL is running on `localhost:3306`. The backend creates the
`foodseer` database on first start, and Flyway creates its tables (see
[Database migrations](#database-migrations)).

```bash
brew services start mysql      # macOS (Homebrew)
sudo systemctl start mysql     # Linux
# Windows: start the MySQL service from the Services panel
```

### 3. Set up Ollama

1. Install Ollama from https://ollama.com/download (on Linux:
   `curl -fsSL https://ollama.com/install.sh | sh`).
2. Download the model the backend uses by default (about 1 GB):

   ```bash
   ollama pull qwen2.5:1.5b
   ```

3. Check that it's running and has the model:

   ```bash
   ollama list        # should list qwen2.5:1.5b
   ollama serve       # only if it isn't running already
   ```

Ollama listens on `http://localhost:11434`. To use a different model or
server, set `FOODSEER_OLLAMA_MODEL` or `FOODSEER_OLLAMA_URL` in `.env`.

If Ollama is down, too slow, or missing the model, `POST /api/chat` answers
503 and the chat page says the assistant is unavailable. The rest of the app
keeps working.

### 4. Run the backend

```bash
cd food-seer-backend
mvn spring-boot:run
```

The backend starts on http://localhost:8080. It reads `.env` from the repo
root. To check it, log in through the API:

```bash
curl -X POST http://localhost:8080/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username":"admin","password":"your-FOODSEER_ADMIN_PASSWORD"}'
```

Staff and admin accounts can't be created from the public sign-up form. Log in
as `admin` and create them on the User Management page (or `POST /api/users`).

### 5. Run the frontend

In a new terminal, from the repo root:

```bash
cd food-seer-frontend
npm ci
npm start
```

The app opens on http://localhost:3000. `npm ci` installs exactly the
versions in `package-lock.json`; use `npm install <package>` only when you
mean to add or change a dependency, and commit the updated lockfile.

## Configuration

Set these in `.env` or as environment variables (an environment variable wins
over `.env`). The defaults are in
`food-seer-backend/src/main/resources/application.properties`, which is
tracked in git; don't put secrets in it. In Docker, `docker-compose.yml` sets
the database, Ollama and fitness-file settings for you.

| Variable | Default | What it does |
| :- | :- | :- |
| `APP_JWT_SECRET` | none (required) | Signs login tokens; at least 32 characters |
| `FOODSEER_ADMIN_PASSWORD` | none | Creates the `admin` account on first start |
| `SPRING_DATASOURCE_URL` | `jdbc:mysql://localhost:3306/foodseer?createDatabaseIfNotExist=true` | Which MySQL database to use |
| `SPRING_DATASOURCE_USERNAME` | `root` | MySQL user |
| `SPRING_DATASOURCE_PASSWORD` | empty | MySQL password |
| `FOODSEER_OLLAMA_URL` | `http://localhost:11434` | Where Ollama listens |
| `FOODSEER_OLLAMA_MODEL` | `qwen2.5:1.5b` | Which model to use (and, in Docker, to download) |
| `FOODSEER_OLLAMA_TIMEOUTMS` | `60000` | Longest wait for a chat answer, in milliseconds |
| `APP_FITNESS_DATA_DIR` | `~/.foodseer/fitness-data` | Where per-user fitness files are kept |
| `REACT_APP_API_URL` | `http://localhost:8080` | Backend URL the frontend calls (see below) |

`REACT_APP_API_URL` is baked into the frontend when it is built. The React
dev server does not read the root `.env`: pass it on the command line
(`REACT_APP_API_URL=http://host:8080 npm start`) or put it in
`food-seer-frontend/.env.local`. Docker Compose reads it from `.env` when it
builds the frontend image.

**Upgrading from the old template setup:** if you made your own
`application.properties` from `application.properties.template`, move your
MySQL password and JWT secret into `.env`. Git replaces your local copy with
the tracked one when you pull. The old default database was named `users`;
to keep using it, set
`SPRING_DATASOURCE_URL=jdbc:mysql://localhost:3306/users?createDatabaseIfNotExist=true`.
You can delete any `src/test/resources/application.properties` you copied for
tests: they now use `src/test/resources/application-default.properties`.

## Database migrations

The schema is managed by [Flyway](https://flywaydb.org). The migrations are in
`food-seer-backend/src/main/resources/db/migration`, and the backend applies
any new ones when it starts:

| Version | What it does |
| :- | :- |
| `V1__baseline.sql` | The whole schema as of Milestone 5, generated by Hibernate from the entities |
| `V2__drop_roles_table.sql` | Drops the unused `roles` table |
| `V3__order_events_type_time_index.sql` | Milestone 8: an index on `order_events (type, occurred_at)` for the Command Center stats |
| `V4__order_events_covering_indexes.sql` | Milestone 8: widens both `order_events` indexes so the stats queries read only the index (see [docs/command-center.md](docs/command-center.md#performance)) |

Hibernate runs with `ddl-auto=validate`: it never changes tables, and the
backend refuses to start if the tables don't match the entities.

- **New database:** Flyway runs every migration in order.
- **Database from before Flyway** (built by the old `ddl-auto=update`):
  Flyway marks it as being at V1 without running V1, then runs V2 and later
  versions. Your data is kept.
- **Changing the schema:** change the entity, then add the next file, for
  example `V3__add_order_notes.sql`, with the SQL for that change. Never edit a
  migration that has been merged: Flyway checksums every applied file and
  refuses to start if one changed. `mvn test` runs every migration on a fresh
  database in CI, so a mismatch fails the build.

## Demo data (Command Center)

Two Spring profiles fill the database for the Kitchen Command Center
(Milestone 8). Neither is on by default.

- **`demo`**, for showing the app: the last 7 days of orders (150–300 a day,
  with lunch and dinner peaks), a few open orders on the board, and a few foods
  near the low-stock threshold. Accounts `demo_staff`, `demo_customer1`–`6` and
  `demo_driver1`–`4`, password `password123`.

  ```bash
  SPRING_PROFILES_ACTIVE=demo docker compose up                     # Docker
  cd food-seer-backend && SPRING_PROFILES_ACTIVE=demo mvn spring-boot:run   # manual
  ```

  Then sign in as `demo_staff` and open 🍳 Command Center.
  `python3 scripts/order_burst.py` places a burst of live orders.
- **`perf`**, for the timing check only: 10,000 orders. Load it into its own
  database, never the demo one. See
  [docs/command-center.md](docs/command-center.md#seed-data-demo-and-perf).

Both skip themselves if their data is already there, and neither reserves
stock or sends live events.

## Using the application

1. **Login** (`/`): log in as `admin` with your `FOODSEER_ADMIN_PASSWORD`, or
   register a customer or driver account.
2. **Preferences** (`/preferences`), for customers:
   - **Step 1:** pick a budget: Budget ($0–$10), Moderate ($0–$20),
     Premium ($0–$35) or No Limit.
   - **Step 2:** tick your allergies and dietary restrictions from the list
     (for example PEANUTS, MILK, GLUTEN). Dishes that contain them are left
     out of your recommendations and the AI assistant's suggestions.
3. **Recommendations** (`/recommendations`): dishes that fit your budget and
   restrictions. You can change your preferences at any time.
4. **AI Assistant** (`/chatbot`), for customers: describe what you want in
   your own words ("something warm and savory for lunch"). Follow-up questions
   keep the context. Each suggested dish appears as a card with **Order This
   Now** and **New Suggestion**. Only real, in-stock dishes without your
   allergens are suggested; see [docs/chatbot-safety.md](docs/chatbot-safety.md).
5. **My Orders** (`/orders`): follow each order as the driver claims, picks up
   and delivers it, without reloading. Once an order is delivered, rate each
   dish once (0.5 to 5 stars).

Staff and admins manage the menu, inventory and orders; drivers claim and
deliver orders on the Driver Dashboard. The pages are listed in
[food-seer-frontend/README.md](food-seer-frontend/README.md).

## API endpoints

A few common ones; [docs/authorization-matrix.md](docs/authorization-matrix.md)
lists every endpoint and which roles may call it.

| Endpoint | What it does |
| :- | :- |
| `POST /auth/login` | Log in; returns a JWT |
| `POST /auth/register` | Create a customer or driver account |
| `GET /api/users/me` | The signed-in user |
| `PUT /api/users/me/preferences` | Save budget and dietary restrictions |
| `GET /api/foods/safe` | The menu with the signed-in customer's allergies, budget and stock applied ([docs/safe-menu.md](docs/safe-menu.md)) |
| `POST /api/chat` | Ask the AI assistant |

**Login request and response:**

```json
{ "username": "admin", "password": "your-FOODSEER_ADMIN_PASSWORD" }
```

```json
{ "accessToken": "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...", "tokenType": "Bearer" }
```

**Update preferences** (`costPreference` is `budget`, `moderate`, `premium`
or `no-limit`):

```json
{ "costPreference": "moderate", "dietaryRestrictions": "PEANUTS, MILK" }
```

**Chat request** (`history` is optional: earlier turns, oldest first; only the
last few are used):

```json
{
  "message": "anything cheaper?",
  "history": [
    { "role": "user", "content": "I'm tired and want comfort food" },
    { "role": "assistant", "content": "The chicken noodle soup would be cozy." }
  ]
}
```

**Chat response** (`foods` are already checked against the menu, stock and
the customer's saved allergies; `notice` is set only when a suggestion was
left out):

```json
{
  "message": "The vegetable soup is cheaper and just as warm.",
  "foods": [
    { "id": 15, "foodName": "VEGETABLE SOUP", "price": 6, "calories": 180, "allergies": ["SOY"] }
  ],
  "notice": null
}
```

If the model is down, too slow, or not installed, the response is `503` with
`{"message": "..."}` instead.

## Testing

| What | Command | Needs |
| :- | :- | :- |
| Backend unit and integration tests | `cd food-seer-backend && mvn test` | MySQL on `localhost:3306` |
| Browser (Selenium) tests | `cd food-seer-backend && mvn test -Pe2e` | MySQL, Chrome, and the frontend on :3000 |
| Frontend tests with coverage | `cd food-seer-frontend && npm test -- --coverage --watchAll=false` | Nothing |
| M0 trace-back eval | `cd food-seer-backend && mvn test -Dtest=M0TraceEval` | Nothing |
| Chat safety eval | `cd food-seer-backend && mvn test -Dtest=ChatSafetyEval` | Nothing |

- **`mvn test`** uses its own database, `food_seer_test`, and a test-only JWT
  secret, both from `src/test/resources/application-default.properties`, so it
  needs no `.env` and never touches the app's database. It skips the Selenium
  tests, which are tagged `e2e`. The JaCoCo report is written to
  `target/site/jacoco/index.html`.
- **`mvn test -Pe2e`** runs only the Selenium tests. Each test starts the
  backend itself on :8080, so stop any backend you have running, and start the
  frontend first (`npm start`, or `npm run build` and serve `build/`).
- **CI** (`.github/workflows/run-tests.yml`) runs three jobs on every push and
  pull request: backend tests on a fresh MySQL 8.4 (so every migration and the
  schema validation run each time), Jest with coverage plus a production
  build in which any ESLint warning fails, and the Selenium tests against the
  built frontend once both pass. Coverage from both goes to Codecov.

## Troubleshooting

#### Port already in use

Port 8080 (backend) or 3000 (frontend) is taken, often by an earlier run:

```bash
lsof -i :8080                    # macOS / Linux: see what holds it
lsof -ti :8080 | xargs kill      # and stop it
netstat -ano | findstr :8080     # Windows; then taskkill /PID <PID> /F
```

In Docker, `docker compose down` frees both.

#### The backend won't start

Read the first error in its output:

- **"APP_JWT_SECRET is not set"** or **"too short"**: set it in `.env` (see
  [step 1](#1-create-your-env-file)).
- **"Schema-validation: missing table"** or **"missing column"**: the
  database doesn't match the entities. Usually an entity changed without a
  migration; add one (see [Database migrations](#database-migrations)).
- **"Validate failed: Migrations have failed validation"**: a merged migration
  file was edited. Put it back and add a new migration instead.
- **Communications link failure / Access denied**: MySQL isn't running, or the
  `SPRING_DATASOURCE_*` settings in `.env` are wrong.

#### Wrong Java version

```bash
java -version     # needs 21
mvn -version      # shows the JDK Maven actually uses
export JAVA_HOME=$(/usr/libexec/java_home -v 21)   # macOS, if Maven picks another JDK
```

#### Maven dependencies won't download

```bash
mvn -U clean test-compile    # force Maven to re-check its repositories
```

#### Frontend install problems

```bash
cd food-seer-frontend
rm -rf node_modules
npm ci
```

Don't delete `package-lock.json`: it pins the versions CI and Docker use.

#### Docker

- **`required variable APP_JWT_SECRET is missing a value`**: create `.env`
  (`cp .env.example .env`) and set it.
- **A build fails after a dependency change:** `docker compose build --no-cache`.
- **Start over with empty data:** `docker compose down -v`.
- **Permission denied on Linux:** `sudo usermod -aG docker $USER`, then log
  out and back in.

#### The frontend can't reach the backend (CORS or network errors)

- Check that the backend is running on port 8080.
- Check that the frontend calls the right backend: `REACT_APP_API_URL`,
  default `http://localhost:8080`. It is fixed when the frontend is built or
  `npm start` starts, so restart or rebuild after changing it.
- Check the browser console and network tab for the exact error.

#### Login fails

- Check that the backend log says it created the `admin` account. It is only
  created when no admin exists and `FOODSEER_ADMIN_PASSWORD` is set.
- Try the login with `curl` (see [step 4](#4-run-the-backend)).

#### "The assistant is unavailable right now" (503 from `/api/chat`)

- **Ollama isn't running, or is elsewhere:** run `ollama serve`, or set
  `FOODSEER_OLLAMA_URL`. `curl http://localhost:11434` should answer
  "Ollama is running".
- **The model isn't installed:** `ollama pull qwen2.5:1.5b` (or the model in
  `FOODSEER_OLLAMA_MODEL`). In Docker, check `docker compose logs ollama-pull`.
- **It took too long:** the first question after Ollama starts is the slowest,
  because the model has to load. Ask again, or raise
  `FOODSEER_OLLAMA_TIMEOUTMS`.

#### The AI Assistant link isn't shown

It is for customers only. Log in with a customer account, not admin or staff.

## Getting help

1. Check the [GitHub Issues](https://github.com/billameen/CSC510-Section1-Group2-Proj3-FoodSeer/issues).
2. Watch the demo videos linked in the README.
3. Read [CONTRIBUTING.md](CONTRIBUTING.md) before opening a pull request.
