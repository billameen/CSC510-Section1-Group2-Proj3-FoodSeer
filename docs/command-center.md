# Kitchen Command Center (Milestone 8)

A full-screen, live view of the kitchen for a wall screen: every open order as a ticket, the day's numbers, stage times, what is about to run out, and open allergy incidents. It is at **`/command-center`** for staff and admins (🍳 **Command Center** in the nav), and is backed by `GET /api/ops/summary` and `GET /api/ops/board`.

![The Command Center in kiosk mode at 1920×1080, 24 h window, demo seed](images/command-center-kiosk-1920.png)

*Kiosk mode at 1920×1080 with the `demo` seed loaded and the 24 h window selected. The light (normal) theme is in [images/command-center-1920.png](images/command-center-1920.png). Both fit one 1080p screen. The KPI numbers are 48 px in the normal theme and about 53 px in kiosk mode (the issue asks for at least 32 px).*

## Contents

- [Command Center or reports?](#command-center-or-reports)
- [What is on the screen](#what-is-on-the-screen)
- [What each number means](#what-each-number-means)
- [How the numbers are computed](#how-the-numbers-are-computed)
- [stock.low](#stocklow)
- [Time zones](#time-zones)
- [Settings](#settings)
- [Seed data: demo and perf](#seed-data-demo-and-perf)
- [Performance](#performance)
- [Tests](#tests)
- [Known limits](#known-limits)

## Command Center or reports?

There used to be one "Dashboard" (`/order-dashboard`, `/inventory-dashboard`). It loads totals once and never updates. We kept it and renamed it, so the two are easy to tell apart:

| | Command Center | Order report / Inventory report |
| :- | :- | :- |
| For | The kitchen, now | An admin looking back |
| Who | Staff and admins | Admins |
| Updates | Live (events), summary re-read every 30 s | Once, when the page opens |
| Shows | Open tickets, stage times, on-time %, low stock, incidents | Every order ever, ratings, stock value, allergy breakdown |

Each report has a banner that points to the Command Center. Order Management has a button for each.

## What is on the screen

- **Ticket board.** Three columns: Placed, Claimed and Picked Up.
  - Each ticket shows its items, the driver, and any allergy restrictions. For an allergic customer it also shows whether staff and the driver have each acknowledged the hand-off.
  - Each ticket has an age timer. It turns ⚠ amber at `ticket-amber-minutes` (10) and ⛔ red at `ticket-red-minutes` (20). Every color comes with an icon and a label, so it never relies on color alone.
  - Each column shows its oldest `board-column-cap` (5) tickets, then "+N more". The header count includes them all.
- **KPI tiles.** Each tile has a 7-day sparkline:
  - orders and revenue for the selected window
  - average delivery time, with its p90
  - on-time %
  - cancel rate
- **Charts:**
  - Orders per hour, today vs. yesterday.
  - Time per stage: average and p90 for Placed → Claimed, Claimed → Picked Up and Picked Up → Delivered.
  - The top 5 dishes.
- **Low stock.** Foods below `low-stock-threshold` (10), lowest first. Each has a level bar: full is twice the threshold, and the white tick marks the threshold. An item flashes when `stock.low` arrives.
- **Incidents.** Allergy incidents waiting for staff review, or confirmed but not yet acknowledged by the restaurant. New ones slide in at the top. Clicking one opens Allergy Incidents.
- **Window.** Today (from midnight), 24 h, or 7 days (today and the six days before). This sets the KPIs, the stage times and the top dishes. The sparklines are always the last 7 days, and the hourly chart is always today vs. yesterday.
- **Kiosk mode.** Goes full screen, hides the nav, and switches to a dark theme with larger type. Leaving full screen (Esc) leaves kiosk mode.
- **Enable sound.** Plays a short chime for each new order. Browsers block audio until the user interacts with the page, so the chime is created inside this click and is off until then. It is made with Web Audio, so there is no sound file.

### Live behaviour

The page uses the M6 stream ([live-updates.md](live-updates.md)). The new `useLiveEvents` hook hands each event to the page as it arrives.

| Event | What the page does |
| :- | :- |
| `order.event` PLACED | Re-reads the board (the event has no items), and the new ticket slides into Placed. Plays the chime if sound is on. |
| `order.event` CLAIMED / PICKED_UP | Moves the ticket to its new column at once, with the driver from the event. No request is made. |
| `order.event` DELIVERED / CANCELLED | Shows "✓ Delivered" or "✕ Cancelled" on the ticket, slides it off, and removes it after 600 ms. |
| `order.event` ALLERGY_ACKNOWLEDGED | Re-reads the board, which updates the hand-off ticks. |
| `stock.low` | Adds or updates the food in Low stock and flashes it for 3 s. |
| `incident.reported` | Slides the incident into the ticker. |
| `resync` (reconnected after a gap) or `poll` (fallback polling) | Re-reads the board and the summary. |

The summary is also re-read every 30 s. Ticket ages count up from the server's `ageSeconds` on the browser's own clock, so a server clock that disagrees with the browser's doesn't skew them. The page never reloads itself.

## What each number means

All counts are for orders **placed** in the window: their PLACED event falls in [from, now).

| Number | Meaning |
| :- | :- |
| Orders | Orders placed in the window |
| Open now | Of those, how many are still Placed, Claimed or Picked Up |
| Avg delivery | Mean time from Placed to Delivered, over the delivered ones |
| p90 | 90th percentile of the same times (nearest rank, see below) |
| On time | Delivered within `target-minutes` (45) of being placed, as a share of delivered orders. Cancelled and still-open orders are not counted either way. |
| Revenue | Sum of order cost (items + delivery fee) for orders that weren't cancelled. Open orders count, because they have been paid for. |
| Cancel rate | Cancelled ÷ orders placed |
| Stage times | Placed → Claimed, Claimed → Picked Up, Picked Up → Delivered: average and p90 over the orders that finished that stage |
| Top dishes | Units ordered per dish in orders that weren't cancelled. `order_lines` has one row per unit. |
| Status counts | Each order's current status, taken from its timeline |

A percentage with nothing to divide by (no delivered orders yet) is shown as "—", not 0%.

## How the numbers are computed

All of it is computed in MySQL (`OpsStatsRepository`), never by loading orders into Java.

**One row per order.** Every stats query starts from one CTE that reduces `order_events` to one row per order, with the time of each stage:

```sql
WITH stages AS (
    SELECT order_id,
           MIN(CASE WHEN type = 'PLACED'    THEN occurred_at END) AS placed_at,
           MIN(CASE WHEN type = 'CLAIMED'   THEN occurred_at END) AS claimed_at,
           MIN(CASE WHEN type = 'PICKED_UP' THEN occurred_at END) AS picked_up_at,
           MIN(CASE WHEN type = 'DELIVERED' THEN occurred_at END) AS delivered_at,
           MIN(CASE WHEN type = 'CANCELLED' THEN occurred_at END) AS cancelled_at
    FROM order_events
    WHERE order_id >= (SELECT COALESCE(MIN(order_id), 9223372036854775807)
                       FROM order_events
                       WHERE type = 'PLACED' AND occurred_at >= :from AND occurred_at < :to)
    GROUP BY order_id
    HAVING placed_at >= :from AND placed_at < :to
)
```

- **It keys on the event type, not `to_status`.** An `ALLERGY_ACKNOWLEDGED` event repeats the order's current status, so `to_status = 'CLAIMED'` would also match an acknowledgment.
- **The `WHERE order_id >= (…)` bound** keeps the GROUP BY from reading all of history. No order with a smaller id than the first one placed in the window can be in the window, so the bound is exact, not a guess. An empty window finds no id and reads nothing. See [Performance](#performance) for why it is there.
- **Pre-M6 orders are left out.** Orders from before Milestone 6 have one `IMPORTED` event, dated when the backfill ran, and no real stage times. They have no PLACED event, so `placed_at` is NULL and the `HAVING` drops them. They never reach an average, a count or a percentile (`OpsStatsTest.importedOrdersAreLeftOutOfTimeAverages`).

**Averages and p90.** MySQL has no `PERCENTILE_CONT`, so p90 is the nearest-rank percentile:

1. Collect each stage's durations, in seconds.
2. Sort them with `ROW_NUMBER() OVER (PARTITION BY stage ORDER BY d)`.
3. Take the row at `CEIL(0.9 * n)`.

For example, ten durations of 1 to 10 minutes give a p90 of the 9th, 9 minutes. The count and the average come from a plain `GROUP BY`, joined to the ranked rows on `rn = CEIL(0.9 * n)`.

**Totals.** For `today` and `7d`, the window is exactly some of the 7 days the sparklines already read, one row per day. So the totals are the sum of those rows, and there is no second pass over the same orders. `24h` isn't day-aligned, so it has its own query. `OpsStatsTest.windowsCoverTheRightDays` checks all three.

**Orders per hour.** `GROUP BY DATE(occurred_at), HOUR(occurred_at)` over the PLACED rows of today and yesterday.

**Window bounds.** These are computed in Java from the server's clock (`OpsWindow`) and passed as parameters. SQL never uses `NOW()`, because MySQL's session time zone can differ from the JVM's. See [Time zones](#time-zones).

## stock.low

When an order's reservation takes a food from **at or above** `low-stock-threshold` to **below** it, `StockService.reserve` writes a `stock.low` outbox message to staff and admins. The payload is `{foodId, foodName, amount, threshold}`.

- **It is part of the order.** The message is written in the order's own transaction, while the food row is still locked. A rolled-back order sends nothing, and the amount in the message is the amount in the table.
- **Once per crossing.** It keeps no state: it fires on the order that crosses, and later orders that take the food lower don't cross again.
- **Again only after a restock.** It fires again only after the amount is back at the threshold or above (a staff restock through Inventory, or a cancelled order's units coming back) and then drops below a second time. Exactly at the threshold is not low.
- Only orders set it off. A staff member setting the amount below the threshold by hand sends nothing, but the food appears in Low stock at the next summary refresh.

`StockLowTest` (unit) and `StockLowOutboxTest` (through `OrderService` and `FoodService` against MySQL) check each of these cases.

## Time zones

`occurred_at` and `created_at` are `LocalDateTime`: wall-clock time in the JVM's time zone, stored without a zone.

- **Hourly buckets use the server's zone.** "Today", the hourly buckets and the daily sparklines are all in that zone, because the window bounds come from `LocalDateTime.now()` in the same JVM.
- **The seeds use the same zone.** They place their orders relative to `LocalDateTime.now()` at startup.
- **Docker.** The backend image and MySQL run in UTC, so in Docker "today" starts at midnight UTC. Run the JVM with `-Duser.timezone=America/New_York` (or set `TZ`) if the restaurant is elsewhere. Do it before any data is written, because existing rows keep the wall-clock times they were written with.

## Settings

All of these are in `application.properties`. Each can be overridden with the environment variable shown.

| Property | Default | Environment variable | What it does |
| :- | :- | :- | :- |
| `foodseer.ops.target-minutes` | 45 | `FOODSEER_OPS_TARGET_MINUTES` | On-time limit, Placed → Delivered |
| `foodseer.ops.low-stock-threshold` | 10 | `FOODSEER_OPS_LOW_STOCK_THRESHOLD` | Low-stock line, and the `stock.low` crossing |
| `foodseer.ops.ticket-amber-minutes` | 10 | `FOODSEER_OPS_TICKET_AMBER_MINUTES` | Ticket age that turns amber |
| `foodseer.ops.ticket-red-minutes` | 20 | `FOODSEER_OPS_TICKET_RED_MINUTES` | Ticket age that turns red |
| `foodseer.ops.board-column-cap` | 5 | `FOODSEER_OPS_BOARD_COLUMN_CAP` | Tickets shown per column before "+N more"; 5 fits a 1080p screen |

The page reads these from `/api/ops/summary` (`config`), so there is one source of truth.

## Seed data: demo and perf

There are two seeds with different jobs.

**How they load:**
- Both write straight to MySQL with `JdbcTemplate.batchUpdate` in batches of 1,000, with `rewriteBatchedStatements=true`, in one transaction. They don't go through the order service, so they reserve no stock, write no outbox rows and push no live events. Hibernate can't batch inserts when ids are `IDENTITY`, which is why they don't use JPA.
- Both use a fixed random seed (510) and place everything relative to startup time, so the same start time gives the same data.
- Both skip themselves if their data is already there.
- Both run after `DataInitializer` has created the menu.

| | `demo` (for showing the app) | `perf` (for the timing check only) |
| :- | :- | :- |
| Orders | The last 7 days plus earlier today, 150–300 a day, with lunch (12–13) and dinner (18–19) peaks | 10,000 over the last 7 days |
| Order events | About 7,000 | About 40,000 (39,408) |
| Stage times | Claim 1–6 min, pick-up 8–18 min, delivery 8–20 min, a little slower at the peaks; about 10% late, about 6% cancelled at a random stage | Same |
| Open orders | 8, aged 2–28 minutes, across all three columns, some past amber or red, some with allergies | 5 |
| Stock | Two foods below the threshold (the stock panel has data) and three just above it (so an order or two shows `stock.low` live) | Unchanged |
| Accounts (password `password123`) | `demo_staff`, `demo_customer1`–`6` (2 and 5 have allergies), `demo_driver1`–`4` | `perf_staff`, `perf_customer1`–`20`, `perf_driver1`–`10` |
| Skips if | `demo_customer1` exists | `perf_customer1` exists |
| Load time (M4 laptop) | About 0.5 s | About 2 s |

**Loading the demo seed:**

```bash
# Docker
SPRING_PROFILES_ACTIVE=demo docker compose up

# Manual setup
cd food-seer-backend
SPRING_PROFILES_ACTIVE=demo mvn spring-boot:run
```

Then sign in as `demo_staff` and open the Command Center.

**Loading the perf seed.** Never use `perf` in a demo: 10,000 orders in a week makes every number look fake. It is not in any default and not in Docker Compose. Load it into **its own database**, so the demo data stays clean:

```bash
cd food-seer-backend
SPRING_PROFILES_ACTIVE=perf \
SPRING_DATASOURCE_URL='jdbc:mysql://localhost:3306/foodseer_perf?createDatabaseIfNotExist=true' \
mvn spring-boot:run -Dspring-boot.run.arguments=--server.port=8082
```

**Scripts.** Both use only the Python standard library.

- **`scripts/order_burst.py`** places a burst of orders from several demo customers through the real API, so they reserve stock and appear live:

  ```bash
  python3 scripts/order_burst.py                                   # 20 orders over 10 s
  python3 scripts/order_burst.py --count 40 --seconds 30
  python3 scripts/order_burst.py --food "TURKEY SANDWICH" --count 3 --max-items 1   # push a near-threshold food below it
  ```

- **`scripts/measure_ops_summary.py`** is the timing check below:

  ```bash
  python3 scripts/measure_ops_summary.py --base-url http://localhost:8082 --user perf_staff
  ```

## Performance

**The target:** with the `perf` dataset loaded, `/api/ops/summary?window=7d` has a median under 300 ms over 20 warm calls. This is measured and recorded here, not asserted in CI.

**Method.**
1. Load `perf` into its own database (above) and start the backend from the packaged jar (`java -jar`).
2. Run `scripts/measure_ops_summary.py`. It signs in as `perf_staff`, then for each window makes 5 untimed warm-up calls and 20 timed calls one after another, and reports the median and max of the wall-clock time of each HTTP call. That covers JSON, security and all the queries.
3. Use `EXPLAIN ANALYZE` on each query against the same database.

**Hardware and software.**
- Apple M4 laptop, 24 GB RAM, macOS 26.5
- Java 21.0.5, Spring Boot 3.1.4
- MySQL 26.10 on the same machine (CI runs MySQL 8.4)
- Python 3.13 client on the same machine

### Results

Final run, 30 Nov 2026, 10,000 orders and 39,408 events:

| Window | Orders in window | Median | Max |
| :- | -: | -: | -: |
| today | 36 | 69.5 ms | 77.7 ms |
| 24h | 1,645 | 113.6 ms | 121.1 ms |
| **7d** | **10,000** | **278.5 ms** | **283.9 ms** |

**Under 300 ms.** A second run gave a 7d median of 284.7 ms. "today" has few orders because the run was at 4 am. It still reads the 7-day sparklines, which is most of its cost.

### How it got there

It didn't pass at first. That's why there is a V4 migration on top of V3:

| Step | 7d median |
| :- | -: |
| V3 index `(type, occurred_at)`, and a `placed` CTE (`… GROUP BY order_id`) joined back to `order_events` | 570.5 ms |
| V4 covering indexes, and the bounded one-pass CTE above | 329.4 ms |
| `today`/`7d` totals summed from the daily rows instead of a second pass | 282.0 ms |
| p90: `COUNT`/`AVG` by `GROUP BY` instead of a second window function | 278.5 ms (stage query 187 → 131 ms server-side) |

**The plan that didn't use the index.** This is `EXPLAIN ANALYZE` of the 7d totals query with the V3 index, trimmed. Because of `GROUP BY order_id`, MySQL ignored `idx_order_events_type_time`. It walked every entry of `idx_order_events_order`, read each row to check its type and time, then joined back to `order_events` and grouped 39,408 rows through a temporary table:

```
-> Aggregate ... (actual time=132..132 rows=1)
    -> Materialize CTE stages (actual time=119..119 rows=10000)
        -> Aggregate using temporary table (actual time=115..115 rows=10000)
            -> Nested loop inner join (actual time=44.6..90.3 rows=39408)
                -> Materialize CTE placed (actual time=44.6..44.6 rows=10000)
                    -> Filter: (type = 'PLACED' and occurred_at >= ... and occurred_at < ...) (actual time=0.726..40.7 rows=10000)
                        -> Index scan on order_events using idx_order_events_order (actual time=0.718..36.5 rows=39408)
                -> Index lookup on e using idx_order_events_order (order_id = p.order_id) (actual time=0.0037..0.00416 rows=3.94 loops=10000)
```

**The plan now (V4).** The daily query, the same CTE plus `GROUP BY DATE(placed_at)`, trimmed:
1. The subquery finds the first order id with a **covering range scan of `idx_order_events_type_time`**: only the window's 10,000 PLACED entries, about 4 ms.
2. The GROUP BY reads **`idx_order_events_order` as a covering range scan** from that id. It streams straight into the aggregate, with no temporary table and no row reads.

```
-> Aggregate using temporary table (actual time=58.6..58.6 rows=7)
    -> Nested loop left join (actual time=38..49.7 rows=10000)
        -> Materialize CTE stages (actual time=37.9..37.9 rows=10000)
            -> Filter: (placed_at >= ... and placed_at < ...) (actual time=0.118..31 rows=10000)
                -> Group aggregate: min(case when type = 'PLACED' ...), min(case when type = 'CLAIMED' ...), ... (actual time=...)
                    -> Filter: (order_events.order_id >= (select #3)) (actual time=0.107..11.3 rows=39408)
                        -> Covering index range scan on order_events using idx_order_events_order over (1 <= order_id) (actual time=0.106..8.39 rows=39408)
                        -> Select #3 (subquery in condition; run only once)
                            -> Aggregate: min(order_events.order_id) (actual time=4.32..4.32 rows=1)
                                -> Covering index range scan on order_events using idx_order_events_type_time
                                   over (type = 'PLACED' AND '2026-11-24 00:00:00' <= occurred_at < '2026-11-30 03:53:24') (actual time=...)
        -> Single-row index lookup on o using PRIMARY (id = s.order_id) (actual time=0.0009..0.0009 rows=1 loops=10000)
```

**The indexes**, both kept in `OrderEvent`'s `@Index` list so `ddl-auto=validate` passes:

| Index | Columns | Added | Used for |
| :- | :- | :- | :- |
| `idx_order_events_type_time` | `type, occurred_at, order_id` | V3, widened in V4 | The PLACED rows in a window: the first order id, and the hourly chart |
| `idx_order_events_order` | `order_id, type, occurred_at` | M6, widened in V4 | The one-row-per-order GROUP BY, and every timeline lookup by order |

**Server-side time per query** (7d, `EXPLAIN ANALYZE`):
- 7-day daily rows: 61 ms
- stage stats with p90: 131 ms
- top dishes: 72 ms
- orders per hour: 6 ms
- 24h totals, only for that window: 51 ms

The rest of the call is low stock, open incidents, security and JSON.

## Tests

| Acceptance criterion | Test |
| :- | :- |
| Stage times, p90 and on-time % match hand-computed values | `ops/OpsStatsTest`: 10 orders with claim times of 1–10 min. Averages 330/300/1650/2280 s; p90 540/300/2700/3540 s; 60% on time; cancel rate 8.3%; revenue 105.00; top dishes; hourly buckets; windows. |
| IMPORTED orders are left out of time averages | `OpsStatsTest.importedOrdersAreLeftOutOfTimeAverages` |
| 7d median under 300 ms on `perf` | Measured above (not in CI) |
| Two-browser: on the board within 1 s, a claim moves it | `frontend/CommandCenterLiveTest` (Selenium, `mvn test -Pe2e`): a customer places an order through Create Order, and it reached the staff board in 142–323 ms in local runs. A driver's claim moves it to Claimed, and the page is never reloaded. |
| Ticket colors change at each threshold | `components/command-center/TicketBoard.test.js` (Jest, fake timers): ok at 9:58 and 9:59, amber at 10:00, still amber at 19:59, red at 20:00 |
| `stock.low` once per crossing, again after a restock | `ops/StockLowTest`, `ops/StockLowOutboxTest` |
| Customers and drivers get 403 on every `/api/ops/*` | `AuthorizationMatrixTest`: rows for `/api/ops/summary` (including `?window=7d` and a bad window, 400) and `/api/ops/board`, plus its every-endpoint-has-a-row check |
| Every chart, sparkline and the stock panel have data on first load with `demo` | `CommandCenter.test.js` (first-load test), and checked against the real `demo` seed in the screenshots above |
| Readable at 1920×1080 | Screenshots above; KPI numbers 48 px (normal) and about 53 px (kiosk) |

Also covered:
- `ops/OpsBoardTest`: open tickets oldest first, with grouped items, driver, allergy and hand-off state.
- `OpsWindowTest`: window bounds and parsing.
- `seed/SeedPlanTest`: demo volume per day, peaks, timelines, open orders, the perf totals, and that the same seed gives the same orders.
- Jest:
  - `ticketAge.test.js` and `ticketBoard.test.js`: the reducer, the cap and age on the browser clock.
  - `CommandCenter.test.js`: live moves, new orders, delivered tickets leaving, "+N more", stock flash, the incident click, the 30 s and `resync` refresh, the window switch, kiosk mode and sound.
  - `useLiveEvents` in `LiveUpdates.test.js`.

## Known limits

- **Legacy status labels.** The board lists orders by their stored status. An open order from before M3 that still has a legacy label ("Placed" rather than `PLACED`) in `orders.status` is not on the board. The stats are not affected, because they read the timeline.
- **3 streams per user.** The M6 stream allows 3 per user ([live-updates.md](live-updates.md)). A wall screen, a laptop and a phone signed in as the same staff member use all three; a fourth tab falls back to polling every 30 s. Give the wall screen its own staff account.
- **Early in the day.** "Today" is thin until the first rush. Switch to 24 h for a fuller picture.
- **Measured on one machine.** The timing above is from one laptop with MySQL on the same machine. A remote database adds network time to each of the five queries.
