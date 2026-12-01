# Authorization matrix

Milestone 2 (security hardening): who may call each backend endpoint. This table is the rule.
`AuthorizationMatrixTest` runs every row of it against the real security
configuration (JWT filter, URL rules and `@PreAuthorize`), with the services
mocked, so a change that opens or closes an endpoint fails the build until this
file and the test are updated together.

## How to read it

| Symbol | Meaning |
|---|---|
| ✅ | Allowed: the request reaches the controller and returns 2xx |
| 401 | Not signed in (no token, or an invalid or expired token) |
| 403 | Signed in, but this role may not call the endpoint |

Columns are the caller: **Anon** (no token), **Customer**, **Driver**, **Staff**, **Admin**.

Two rules apply to every row:

* Only `/auth/**` and CORS preflight (`OPTIONS`) are open without a token. Every
  other request must be authenticated at the URL layer **and** carry its own
  `@PreAuthorize`, so no endpoint is protected by only one of the two.
* An allowed role can still get a business error (400, 404, 409) from the
  service. Those are not authorization results and are not part of this table.

## Auth

| Method | Path | Anon | Customer | Driver | Staff | Admin | Notes |
|---|---|---|---|---|---|---|---|
| POST | `/auth/register` | ✅ | ✅ | ✅ | ✅ | ✅ | Only `CUSTOMER` or `DRIVER` can be registered here; any other role is 400 |
| POST | `/auth/login` | ✅ | ✅ | ✅ | ✅ | ✅ | Username or email |

## Users

| Method | Path | Anon | Customer | Driver | Staff | Admin | Notes |
|---|---|---|---|---|---|---|---|
| GET | `/api/users` | 401 | 403 | 403 | 403 | ✅ | |
| POST | `/api/users` | 401 | 403 | 403 | 403 | ✅ | Admin creates any role, including staff and admin |
| GET | `/api/users/{id}` | 401 | 403 | 403 | 403 | ✅ | |
| PUT | `/api/users/{id}/role` | 401 | 403 | 403 | 403 | ✅ | Unknown or empty role is 400; demoting the last admin is 409 |
| DELETE | `/api/users/{id}` | 401 | 403 | 403 | 403 | ✅ | Deleting yourself or the last admin is 409 |
| GET | `/api/users/me` | 401 | ✅ | ✅ | ✅ | ✅ | |
| PUT | `/api/users/me/preferences` | 401 | ✅ | 403 | 403 | 403 | |
| GET | `/api/users/me/calorieBudget` | 401 | ✅ | 403 | 403 | 403 | |
| POST | `/api/users/me/mealLog` | 401 | ✅ | 403 | 403 | 403 | |
| GET | `/api/users/me/calorieHistory` | 401 | ✅ | 403 | 403 | 403 | |

## Menu, allergens and inventory

| Method | Path | Anon | Customer | Driver | Staff | Admin | Notes |
|---|---|---|---|---|---|---|---|
| GET | `/api/foods` | 401 | ✅ | ✅ | ✅ | ✅ | |
| GET | `/api/foods/{id}` | 401 | ✅ | ✅ | ✅ | ✅ | |
| GET | `/api/foods/withinCalorieBudget` | 401 | ✅ | 403 | 403 | 403 | |
| GET | `/api/foods/safe` | 401 | ✅ | 403 | 403 | 403 | The caller's own safe menu: their allergies, budget tier and stock applied on the server (Milestone 1b) |
| POST | `/api/foods/safe/check` | 401 | ✅ | 403 | 403 | 403 | Which of the sent items (the pantry pairing recipes) touch the caller's own saved allergies (Milestone 1b) |
| POST | `/api/foods` | 401 | 403 | 403 | ✅ | ✅ | |
| POST | `/api/foods/updateFood` | 401 | 403 | 403 | ✅ | ✅ | |
| DELETE | `/api/foods/{id}` | 401 | 403 | 403 | ✅ | ✅ | |
| POST | `/api/foods/orders/{orderId}/{foodId}/rate` | 401 | ✅ own order | 403 | 403 | 403 | Another customer's order is 403. The order must be delivered (409) and each dish is rated once per order (409) |
| GET | `/api/allergens` | 401 | ✅ | ✅ | ✅ | ✅ | |
| POST | `/api/allergens` | 401 | 403 | 403 | ✅ | ✅ | Customers keep custom allergies on their own profile |
| GET | `/api/inventory` | 401 | ✅ | 403 | ✅ | ✅ | |
| POST | `/api/inventory` | 401 | 403 | 403 | ✅ | ✅ | |

## Orders

| Method | Path | Anon | Customer | Driver | Staff | Admin | Notes |
|---|---|---|---|---|---|---|---|
| GET | `/api/orders` | 401 | 403 | 403 | ✅ | ✅ | |
| GET | `/api/orders/fulfilledOrders` | 401 | 403 | 403 | ✅ | ✅ | |
| GET | `/api/orders/unfulfilledOrders` | 401 | 403 | 403 | ✅ | ✅ | |
| GET | `/api/orders/my` | 401 | ✅ | 403 | 403 | 403 | The caller's own orders |
| GET | `/api/orders/my/fulfilled` | 401 | ✅ | 403 | 403 | 403 | |
| GET | `/api/orders/my/unfulfilled` | 401 | ✅ | 403 | 403 | 403 | |
| POST | `/api/orders` | 401 | ✅ | 403 | 403 | 403 | Server sets cost, delivery cost and status (`Placed`) |
| GET | `/api/orders/{id}` | 401 | ✅ own order | ✅ assigned driver | ✅ | ✅ | Another customer, or a driver not assigned to it, is 403 |
| GET | `/api/orders/{id}/events` | 401 | ✅ own order | ✅ assigned driver | ✅ | ✅ | The order's timeline (M6). Same rule as `GET /api/orders/{id}` |
| POST | `/api/orders/{id}` | 401 | 403 | ✅ assigned driver | 403 | 403 | Delivery status update; an unassigned driver is 403 |
| POST | `/api/orders/{id}/cancel` | 401 | ✅ own order | 403 | ✅ | ✅ | Releases reserved stock. A customer only while it's Placed (409 after a driver claims it); staff and admin until it's delivered |
| POST | `/api/orders/{id}/claim` | 401 | 403 | ✅ | 403 | 403 | |
| POST | `/api/stream/ticket` | 401 | ✅ | ✅ | ✅ | ✅ | M6. A single-use ticket, valid 30 s, for opening the live stream |
| GET | `/api/stream?ticket=` | 401 | ticket | ticket | ticket | ticket | M6. Open at the filter level; the ticket is the credential, so a JWT alone is 401. Each user sees only their own events (see docs/live-updates.md); a 4th open stream is 429 |
| GET | `/api/orders/availableOrders` | 401 | 403 | ✅ | 403 | ✅ | |
| GET | `/api/orders/activeOrders/{username}` | 401 | 403 | ✅ self | 403 | ✅ | Another driver's username is 403 |
| POST | `/api/orders/{orderId}/allergy-handoff/acknowledge` | 401 | 403 | ✅ | ✅ | 403 | |
| GET | `/api/orders/{orderId}/allergy-handoff/status` | 401 | 403 | ✅ | ✅ | 403 | |

## Drivers

| Method | Path | Anon | Customer | Driver | Staff | Admin | Notes |
|---|---|---|---|---|---|---|---|
| GET | `/api/driverStats?username={u}` | 401 | 403 | ✅ self | 403 | ✅ | Another driver is 403; an unknown driver is 404 for an admin |

## Allergy incidents and notices

| Method | Path | Anon | Customer | Driver | Staff | Admin | Notes |
|---|---|---|---|---|---|---|---|
| POST | `/api/incidents` | 401 | 403 | 403 | ✅ | ✅ | |
| POST | `/api/incidents/reaction` | 401 | ✅ | 403 | 403 | 403 | Own order only (403 otherwise, checked in the service) |
| GET | `/api/incidents` | 401 | 403 | 403 | ✅ | ✅ | |
| POST | `/api/incidents/{id}/acknowledge` | 401 | 403 | 403 | ✅ | ✅ | |
| POST | `/api/incidents/{id}/confirm` | 401 | 403 | 403 | ✅ | ✅ | |
| POST | `/api/incidents/{id}/dismiss` | 401 | 403 | 403 | ✅ | ✅ | |
| GET | `/api/notifications/my` | 401 | ✅ | 403 | 403 | 403 | |
| GET | `/api/notifications/my/unread-count` | 401 | ✅ | 403 | 403 | 403 | |
| POST | `/api/notifications/{id}/acknowledge` | 401 | ✅ | 403 | 403 | 403 | Own notices only (checked in the service) |

## Chat

| Method | Path | Anon | Customer | Driver | Staff | Admin | Notes |
|---|---|---|---|---|---|---|---|
| POST | `/api/chat` | 401 | ✅ | 403 | ✅ | ✅ | Drivers excluded on purpose, see below |

Drivers cannot use the assistant (decided in Milestone 4). The assistant's job
is to recommend dishes to order, and only customers can place orders
(`POST /api/orders` is customer-only), so a driver would get suggestions they
cannot act on. Staff and admins keep access so they can check what customers
are told; the **AI Assistant** link itself is only shown to customers. If
drivers ever need it, add `DRIVER` to the `@PreAuthorize` on
`ChatController` and change this row and `AuthorizationMatrixTest` together.

## Weekly meal planner (Milestone 7)

| Method | Path | Anon | Customer | Driver | Staff | Admin | Notes |
|---|---|---|---|---|---|---|---|
| POST | `/api/meal-plans` | 401 | ✅ | 403 | 403 | 403 | Plans or replans the caller's own week |
| GET | `/api/meal-plans/current?weekStart=` | 401 | ✅ | 403 | 403 | 403 | 404 until the week has a plan |
| POST | `/api/meal-plans/{id}/meals/{date}/{mealType}/swap` | 401 | ✅ | 403 | 403 | 403 | Own plans only (404 otherwise) |
| PUT | `/api/meal-plans/{id}/meals/{date}/{mealType}/lock` | 401 | ✅ | 403 | 403 | 403 | Own plans only |
| POST | `/api/meal-plans/{id}/meals/{date}/{mealType}/move` | 401 | ✅ | 403 | 403 | 403 | Own plans only; rules checked again on the server |
| POST | `/api/meal-plans/{id}/meals/{date}/{mealType}/order` | 401 | ✅ | 403 | 403 | 403 | Own plans only; goes through `OrderService` |
| POST | `/api/meal-plans/{id}/days/{date}/order` | 401 | ✅ | 403 | 403 | 403 | Own plans only; one order for the day |
| POST | `/api/meal-plans/{id}/meals/{date}/{mealType}/eaten` | 401 | ✅ | 403 | 403 | 403 | Own plans only; today's meals only |
| POST | `/api/meal-plans/{id}/tweak` | 401 | ✅ | 403 | 403 | 403 | Own plans only; 503 if the chat model is down |

Plans hold a customer's allergies and diet, so only that customer can read or
change them. The service looks a plan up by id *and* owner, so another
customer's plan id answers 404 rather than confirming the plan exists. See
[meal-planner.md](meal-planner.md).

## Command Center (Milestone 8)

| Method | Path | Anon | Customer | Driver | Staff | Admin | Notes |
|---|---|---|---|---|---|---|---|
| GET | `/api/ops/summary?window=today\|24h\|7d` | 401 | 403 | 403 | ✅ | ✅ | Any other `window` is 400 |
| GET | `/api/ops/board` | 401 | 403 | 403 | ✅ | ✅ | |

The live `stock.low` message goes to the same audience (staff and admins).
See [command-center.md](command-center.md).

## Errors

Error bodies never include stack traces or SQL. `GlobalExceptionHandler` maps:

| Exception | Status |
|---|---|
| `AccessDeniedException`, `SecurityException` | 403 |
| `ResourceNotFoundException` | 404 |
| `IllegalStateException` | 409 |
| `ChatUnavailableException` (chat model down, too slow, or not installed; only `/api/chat` and the meal plan tweak call the model) | 503 |
| `IllegalArgumentException`, unreadable body, missing or mistyped parameter | 400 |
| Anything else | 500 with a generic message; the details go to the server log only |

## What changed from before Milestone 2

| Endpoint | Before | Now |
|---|---|---|
| `POST /auth/register` with `role: staff` | Created a staff account | 400; an admin creates staff with `POST /api/users` |
| `GET /api/orders`, `fulfilledOrders`, `GET /api/orders/{id}` | Any customer could read every order, including other customers' allergies | Staff and admin, or the order's own customer or assigned driver |
| `GET /api/orders/**`, `POST /api/orders/**` | `permitAll` at the URL layer | Authenticated, plus a role rule on each method |
| `POST /api/orders/fulfillOrder` | Customers could fulfill orders | Staff and admin (removed in Milestone 3: stock is reserved at order time and delivery completes the order) |
| `POST /api/orders` | Trusted the browser's `cost`, `deliveryCost` and `status` | Computed on the server; always starts as `Placed` |
| `POST /api/foods`, `updateFood`, `DELETE /api/foods/{id}` | No role check | Staff and admin |
| `POST /api/inventory` | Customers could rewrite inventory | Staff and admin |
| `POST /api/allergens` | Any signed-in user | Staff and admin |
| Rating a dish | Any signed-in user, any order | The order's own customer, once per dish |
| `/api/my-orders...` | `GET /api/orders/my-orders...` | `GET /api/orders/my...` |
| HTTP Basic | Enabled alongside JWT | Disabled |

## Existing staff accounts

Before Milestone 2 anyone could pick "Staff" on the public sign-up form, so
a database may hold staff accounts that nobody approved. They are **not**
demoted automatically: the database doesn't record whether a staff account
signed up itself or was promoted by an admin, so a blanket migration would
also demote real staff.

Instead, after deploying, an admin should open User Management, review every
account with the Staff role, and change any that shouldn't be staff to
Customer. From then on, staff accounts can only be created or promoted by an
admin.

## Setup change

The default admin's password now comes from the `FOODSEER_ADMIN_PASSWORD`
environment variable (see INSTALL.md). It is used only when no `admin`
account exists, so existing databases keep their current admin password.
