# 🍽️ Food Seer - Smart Meal Recommendation System 🍽️

[![Build & Test](https://github.com/billameen/CSC510-Section1-Group2-Proj3-FoodSeer/actions/workflows/run-tests.yml/badge.svg?branch=development)](https://github.com/billameen/CSC510-Section1-Group2-Proj3-FoodSeer/actions/workflows/run-tests.yml?query=branch%3Adevelopment)
[![Tests](https://img.shields.io/endpoint?url=https://raw.githubusercontent.com/billameen/CSC510-Section1-Group2-Proj3-FoodSeer/badges/tests.json)](https://github.com/billameen/CSC510-Section1-Group2-Proj3-FoodSeer/actions/workflows/run-tests.yml?query=branch%3Adevelopment)
[![codecov](https://codecov.io/gh/billameen/CSC510-Section1-Group2-Proj3-FoodSeer/branch/development/graph/badge.svg)](https://app.codecov.io/gh/billameen/CSC510-Section1-Group2-Proj3-FoodSeer)
[![Style: Checkstyle](https://github.com/billameen/CSC510-Section1-Group2-Proj3-FoodSeer/actions/workflows/style.yml/badge.svg?branch=development)](https://github.com/billameen/CSC510-Section1-Group2-Proj3-FoodSeer/actions/workflows/style.yml?query=branch%3Adevelopment)
[![Format: Spotless + Prettier](https://github.com/billameen/CSC510-Section1-Group2-Proj3-FoodSeer/actions/workflows/format.yml/badge.svg?branch=development)](https://github.com/billameen/CSC510-Section1-Group2-Proj3-FoodSeer/actions/workflows/format.yml?query=branch%3Adevelopment)
[![Lint: ESLint](https://github.com/billameen/CSC510-Section1-Group2-Proj3-FoodSeer/actions/workflows/lint.yml/badge.svg?branch=development)](https://github.com/billameen/CSC510-Section1-Group2-Proj3-FoodSeer/actions/workflows/lint.yml?query=branch%3Adevelopment)
[![Mutation Tests](https://github.com/billameen/CSC510-Section1-Group2-Proj3-FoodSeer/actions/workflows/mutation.yml/badge.svg?branch=development)](https://github.com/billameen/CSC510-Section1-Group2-Proj3-FoodSeer/actions/workflows/mutation.yml?query=branch%3Adevelopment)
[![Mutation score](https://img.shields.io/endpoint?url=https://raw.githubusercontent.com/billameen/CSC510-Section1-Group2-Proj3-FoodSeer/badges/mutation.json)](https://github.com/billameen/CSC510-Section1-Group2-Proj3-FoodSeer/actions/workflows/mutation.yml?query=branch%3Adevelopment)
[![Docs](https://github.com/billameen/CSC510-Section1-Group2-Proj3-FoodSeer/actions/workflows/docs.yml/badge.svg?branch=development)](https://billameen.github.io/CSC510-Section1-Group2-Proj3-FoodSeer/)
[![Chat: GitHub Discussions](https://img.shields.io/badge/chat-GitHub%20Discussions-blue?logo=github)](https://github.com/billameen/CSC510-Section1-Group2-Proj3-FoodSeer/discussions)
[![M0 Eval](https://github.com/billameen/CSC510-Section1-Group2-Proj3-FoodSeer/actions/workflows/m0-eval.yml/badge.svg?branch=development)](https://github.com/billameen/CSC510-Section1-Group2-Proj3-FoodSeer/actions/workflows/m0-eval.yml?query=branch%3Adevelopment)
[![Chat Safety Eval](https://github.com/billameen/CSC510-Section1-Group2-Proj3-FoodSeer/actions/workflows/chat-eval.yml/badge.svg?branch=development)](https://github.com/billameen/CSC510-Section1-Group2-Proj3-FoodSeer/actions/workflows/chat-eval.yml?query=branch%3Adevelopment)
[![Safe Menu Eval](https://github.com/billameen/CSC510-Section1-Group2-Proj3-FoodSeer/actions/workflows/safe-menu-eval.yml/badge.svg?branch=development)](https://github.com/billameen/CSC510-Section1-Group2-Proj3-FoodSeer/actions/workflows/safe-menu-eval.yml?query=branch%3Adevelopment)
[![License: MIT](https://img.shields.io/badge/license-MIT-yellow.svg)](LICENSE.md)
[![DOI](https://zenodo.org/badge/1454754702.svg)](https://zenodo.org/badge/latestdoi/1454754702)

## 🎬 Teaser

[![Food Seer teaser: click to watch on YouTube](https://img.youtube.com/vi/LPbESfwvYXQ/maxresdefault.jpg)](https://youtu.be/LPbESfwvYXQ)

[🎬 Food-Seer- Teaser video](https://vimeo.com/1237864579?share=copy&fl=sv&fe=ci)

---

## 🆕 What each team added

Food Seer was built by CSC510 teams in Fall 2025 ([original repo](https://github.com/rishi082000/CSC510-Section2-Group7-Proj3)). In Fall 2026 it was extended twice: first by Group 5 in Project 2, then by Section 1, Group 2 in Project 3.

### Project 3 (Fall 2026): Section 1, Group 2

| Milestone | What it does | Docs |
| :- | :- | :- |
| **M0 (ours): safe menu eval** | Our M0 claim for the Project 3 work: on every page that lists food (safe menu, Personal Diet, pantry pairing, AI assistant, meal planner), 0 dishes containing something the customer ruled out, at least 0.95 of the safe dishes kept, and fewer unsafe dishes than the code we inherited. 609 simulated customers on 101 menus, scored against hand-written ground truth, and it catches three filters broken on purpose. Runs in CI as **Safe Menu Eval**. First run: **FAIL**. Every checkbox and diet was at 0, but "celiac" and "seafood", typed in Personal Diet's free-text box, were not understood (6,874 unsafe dishes on the safe menu). After a spiral review in [#22](https://github.com/billameen/CSC510-Section1-Group2-Proj3-FoodSeer/issues/22) (persevere), the matcher learned both words. Now: **PASS**, 0 unsafe dishes on every page (the inherited code showed up to 312,883), with retention unchanged at 0.991. Ingredient names such as "whey" are still reported as a known gap. | [docs/safe-menu.md](docs/safe-menu.md#the-safe-menu-eval-our-m0) |
| **M1: allergen safety and the M0 spiral review** | Took the failing M0 eval through a spiral review, with every run saved. Multi-word restrictions now cover each word's allergens, "free-from" food tags such as `DAIRY-FREE` no longer count as the allergen, and customer reports wait for staff review before anyone is alerted. Recall rose from 0.890 to 0.960. Precision stayed at 0.285, and a ceiling experiment showed no honest change to the service could reach 0.70, so the claim was revised to a 0.28 no-regression floor. Reports still print that 0.70 is not met. | [Spiral review](docs/allergy-trace-back.md#what-the-spiral-review-tried-milestone-1) |
| **M1b: one allergy check for every page** | The server now decides what a customer may be shown, with one rule (`MenuSafety`) shared by the AI assistant, the meal planner and every page that lists food. Quiz, Recommendations, Personal Diet and pantry pairing used to filter in the browser, each its own way ("peanuts" didn't hide a PEANUT dish); now they show what `GET /api/foods/safe` or the server's other lists return. Vegan and vegetarian diets expand into allergens, budget tiers are an enum, and Premium has no price cap. A test checks the assistant and the safe menu agree on every seeded dish. | [docs/safe-menu.md](docs/safe-menu.md) |
| **M2: security hardening** | One role × endpoint table that every API call is checked against: public sign-up is customers and drivers only, customers see only their own orders, the server prices orders, menu and inventory writes are staff/admin only, and errors no longer leak internals. `AuthorizationMatrixTest` runs the whole table and fails if an endpoint is added without a row or a role rule. | [docs/authorization-matrix.md](docs/authorization-matrix.md) |
| **M3: order state machine** | Orders move Placed → Claimed → Picked Up → Delivered, or to Cancelled, through one transition table, and any other move is refused with 409. Stock is reserved when an order is placed (all or nothing) and returned on cancel, drivers are credited once, two drivers can't claim the same order, and deleting a food or user no longer rewrites or deletes past orders. Customers can cancel an order until a driver claims it. | [docs/order-lifecycle.md](docs/order-lifecycle.md) |
| **M4: grounded, allergy-safe chat** | The AI Assistant recommends only real, in-stock dishes, by id, and never one with something on the customer's allergy list: unsafe dishes are hidden from the model and every suggestion is checked again with the trace-back matcher. Follow-up questions keep their context, cards match exactly the dishes suggested, and a stopped model gives a clear "assistant unavailable" (503) instead of a fake reply. Runs in CI as **Chat Safety Eval**: 0 of 9,288 unsafe suggestions from an adversarial mock model reached a customer. | [docs/chatbot-safety.md](docs/chatbot-safety.md) |
| **M5: one-command setup and CI** | A fresh clone now starts with `docker compose up --build`: MySQL, Ollama (which pulls the chat model), the backend and the frontend, all configured from one `.env` file. Before, a fresh clone couldn't start at all: the properties template it needed had been deleted. Flyway manages the schema through versioned migrations (now V1 to V7) instead of Hibernate's `ddl-auto=update`, and the frontend reads the backend's address from `REACT_APP_API_URL`. CI was split into backend, frontend and Selenium jobs on a fresh MySQL 8.4, with ESLint warnings failing the build (it had been running with `CI=false`, which hid them), and the badges point at this repo. Generated Javadoc, videos, course PDFs and IDE files were taken out of the repo. Later, Checkstyle, Spotless, Prettier, ESLint and PITest were added, each with its own CI check and badge (see [Code Quality](#-code-quality)). | [INSTALL.md](INSTALL.md) |
| **M6: live order updates** | Every order change is recorded in a timeline and pushed to the right people as it happens, through a transactional outbox and Server-Sent Events with single-use stream tickets. Drivers, customers and staff see claims, pickups, deliveries and cancels without refreshing, and allergy alerts appear on the customer's screen the moment trace-back sends them. Measured: p95 193 ms from commit to the client, with 200 streams held for 5 minutes and no drops. | [docs/live-updates.md](docs/live-updates.md) |
| **M7: weekly meal planner** | Customers plan a whole week at `/meal-planner`: 21 meals of real dishes that keep each day within 10% of their calorie target, never touch their saved allergies, stay under a weekly price cap set from their budget preference, and don't repeat a dish more than twice or in two meals in a row. A seeded greedy fill, local search and pair moves keep plans repeatable, and when the menu or the cap can't reach the target the shortfall is spread and explained, never closed with an unsafe dish. Swap, lock, drag, order a meal or a day through the normal order path, mark meals eaten, or ask the assistant in plain words; the model only proposes five settings, each checked by the server. Checked on 1,000 random menus and allergy profiles. | [docs/meal-planner.md](docs/meal-planner.md) |
| **M8: kitchen command center** | A live wall-screen view for staff at `/command-center`: a ticket board whose tickets move between Placed, Claimed and Picked Up as drivers act and turn amber then red as they age, KPI tiles with 7-day sparklines, stage-time and top-dish charts, a low-stock panel fed by a new `stock.low` event (sent once per threshold crossing), an incident ticker, and a kiosk mode. The numbers are computed in MySQL with a one-row-per-order CTE and a `ROW_NUMBER` p90. `EXPLAIN` showed the first index went unused, and a V4 covering index fixed it: 7-day summary over 10,000 orders, median 279 ms. `demo` and `perf` seed profiles load with batched JDBC. | [docs/command-center.md](docs/command-center.md) |

### Project 2 (Fall 2026): Group 5

| Milestone | What it does | Docs |
| :- | :- | :- |
| **M0: risk-killer eval** | Measures whether allergy trace-back warns the right customers (recall) without warning everyone else (precision), on 500 simulated incidents. Runs in CI as **M0 Eval**. It first failed (recall 0.890, precision 0.287 against targets of 0.95 and 0.70); M1 above covers what happened next. | [M0 section](docs/allergy-trace-back.md#m0-the-risk-killer-eval) |
| **Allergy incident trace-back** | When a restaurant or a customer reports an allergic reaction, Food Seer finds other customers who ate the same dishes in that time window and have a matching allergy, and sends each a private safety notice. Staff acknowledge the incident and attach an offer. | [docs/allergy-trace-back.md](docs/allergy-trace-back.md) |
| **Fitness-based calorie tracking** | Turns a customer's fitness data into a daily calorie budget, tracks calories from today's orders and logged meals, and recommends foods that fit what is left (Personal Diet page). | [docs/personal-diet.md](docs/personal-diet.md) |
| **Pantry-Paired Ordering** | Matches restaurant entrees with recipes based on ingredients the customer already has in their pantry. Shows ingredient-match percentages, missing ingredients, preparation time, and cooking instructions, while respecting dietary restrictions. Customers can select or skip suggested recipes. | [docs/pantry-pairing.md](docs/pantry-pairing.md) |

The **M0 Eval** badge above fails whenever the claim fails, with no tuning to pass, so the number is honest and reproducible (`cd food-seer-backend && mvn -Dtest=M0TraceEval test`). The **Safe Menu Eval** badge, our own M0, works the same way (`cd food-seer-backend && mvn -Dtest=SafeMenuEval test`).

## 🎉 Welcome to Food Seer!

**Food Seer** takes the stress out of choosing what to eat by turning meal selection into a smart and personalized experience. Whether you're in the mood for a quick quiz or a natural conversation, Food Seer helps you find the perfect meal based on your preferences, mood, and budget. Start a short quiz or chat with our AI assistant — and receive a tailored meal suggestion in seconds.

---

## Table of Contents

- [🍽️ Food Seer - Smart Meal Recommendation System 🍽️](#️-food-seer---smart-meal-recommendation-system-️)
  - [🎬 Teaser](#-teaser)
  - [🆕 What each team added](#-what-each-team-added)
    - [Project 3 (Fall 2026): Section 1, Group 2](#project-3-fall-2026-section-1-group-2)
    - [Project 2 (Fall 2026): Group 5](#project-2-fall-2026-group-5)
  - [🎉 Welcome to Food Seer!](#-welcome-to-food-seer)
  - [Table of Contents](#table-of-contents)
  - [💡 Why This Project?](#-why-this-project)
  - [📈 Use Cases](#-use-cases)
    - [1. User](#1-user)
    - [2. Admin](#2-admin)
    - [3. Driver](#3-driver)
  - [🚀 Key Features](#-key-features)
  - [Technology Stack](#technology-stack)
  - [🔧 Installation](#-installation)
  - [🎥 Demo Video](#-demo-video)
  - [📊 Project Poster](#-project-poster)
  - [📚 Case Studies](#-case-studies)
  - [🎓 Academic Paper Guidance](#-academic-paper-guidance)
  - [🤝 Contribution Guidelines](#-contribution-guidelines)
  - [📈 Code Coverage](#-code-coverage)
  - [🧹 Code Quality](#-code-quality)
  - [📖 Documentation](#-documentation)
  - [🤖 AI Use Disclosure](#-ai-use-disclosure)
  - [🌐 Future Scope](#-future-scope)
  - [🙌 Contributors](#-contributors)
  - [🙏 Acknowledgements](#-acknowledgements)
  - [💡 Feedback](#-feedback)
  - [💬 Chat with us](#-chat-with-us)
  - [Governance Model](#governance-model)
  - [🔔 Notifications](#-notifications)
  - [📅 Funding Information](#-funding-information)
    - [Funding \& Support](#funding--support)
  - [📎 Recommended Citation](#-recommended-citation)
  - [⚠️ Disclaimer](#️-disclaimer)

---

## 💡 Why This Project?

Menu overload is real — and decision fatigue hits hard when you're hungry. Food Seer eliminates the guesswork by guiding users toward a meal that fits their lifestyle and cravings without the hassle of scrolling through endless options.

We built Food Seer to:

- ✅ Reduce menu fatigue and decision stress  
- 🤖 Provide personalized suggestions via **AI chat**  
- ❓ Offer a quiz-based food recommendation system  
- 🛒 Streamline ordering into a simple “choose and order” flow  
- 🧾 Empower staff with inventory, user, and order management tools
- 🚚 Enable drivers to select orders with transparent compensation and earnings tracking

Food Seer bridges **AI-driven personalization** with **restaurant efficiency** — improving both customer experience and backend operations.

---

## 📈 Use Cases

### 1. User
The core customer experience centers on choice and feedback.
* **Direct Ordering:** Users can order food directly by filtering based on **allergies** and **food ratings**.
* **AI Chatbot:** Users can interact with an improved AI chatbot to receive personalized meal recommendations.
* **Mood Quiz:** Users can take a quick interactive quiz to get recommendations based on their current mood.
* **Rating System:** Once food is delivered, users can rate their meal to provide feedback.

### 2. Admin
Admins manage the platform using two specific dashboards.
* **Order Dashboard:** Staff and admins can view all incoming orders and cancel ones that can't be completed. Orders are fulfilled when the driver delivers them.
* **Food Dashboard:** Admins can manage the food inventory and update stock levels/menu items.

### 3. Driver
Drivers have autonomy over their deliveries and earnings visibility.
* **Order Selection:** Drivers can view available orders along with the specific **compensation** for each.
* **Delivery Workflow:** Drivers can choose to accept an order and, upon completion, mark it as **delivered**.
* **Earnings:** Drivers can view their **total compensation** accrued over time.

---

## 🚀 Key Features

- **Interactive Quiz System** to generate meal recommendations  
- **Ollama-powered AI chatbot** for conversational food suggestions, using the local `qwen2.5:1.5b` model by default (see [INSTALL.md](INSTALL.md#3-how-to-set-up-ollama))  
- **Clean, tab-based UI** for seamless navigation between ordering, recommendations, and account features  
- **Back-end systems** for inventory, ordering, session management, and user accounts  
- **Automated tests**: 1,157 backend tests (95% line coverage), 35 browser tests, and 143 frontend Jest tests (53% line coverage); see [Code Coverage](#-code-coverage). The **Tests** badge at the top always has the current count.  

---

## Technology Stack

<code><a href="https://www.javascript.com/" target="_blank"><img height="50" src="https://cdn.freelogovectors.net/wp-content/uploads/2020/11/javascript_logo-768x873.png"></a></code>
<code><a href="https://developer.mozilla.org/en-US/docs/Glossary/HTML5" target="_blank"><img height="50" src="https://cdn.pixabay.com/photo/2017/08/05/11/16/logo-2582748_1280.png"></a></code>
<code><a href="https://www.java.com/" target="_blank"><img height="50" src="https://www.vectorlogo.zone/logos/java/java-icon.svg"></a></code>
<code><a href="https://www.mysql.com/" target="_blank"><img height="50" src="https://www.svgrepo.com/show/303251/mysql-logo.svg"></a></code>
<code><a href="https://www.npmjs.com/" target="_blank"><img height="50" src="https://www.svgrepo.com/show/452077/npm.svg"></a></code>
<code><a href="https://react.dev/" target="_blank"><img height="50" src="https://www.svgrepo.com/show/452092/react.svg"></a></code>
<code><a href="https://spring.io/projects/spring-boot" target="_blank"><img height="50" src="https://spring.io/img/projects/spring-boot.svg"></a></code>
<code><a href="https://ollama.com" target="_blank"><img height="50" src="https://cdn.jsdelivr.net/gh/homarr-labs/dashboard-icons/svg/ollama.svg"></a></code>

---

## 🔧 Installation

To set up the project locally, follow these steps.


**Clone the Repository:**
```bash
git clone https://github.com/billameen/CSC510-Section1-Group2-Proj3-FoodSeer.git
```
Then, with Docker installed:

```bash
cp .env.example .env          # set APP_JWT_SECRET and FOODSEER_ADMIN_PASSWORD in it
docker compose up --build     # app on http://localhost:3000
```

[INSTALL.md](INSTALL.md) has the details, and a manual setup without Docker.

---

## 🎥 Demo Video
See the application in action.

**Project 3 feature walkthrough:** the grounded, allergy-safe AI assistant (M4) and the weekly meal planner (M7). Click to watch on YouTube.

[![Food Seer Project 3 feature walkthrough](https://img.youtube.com/vi/LkgLePQRX4Y/maxresdefault.jpg)](https://youtu.be/LkgLePQRX4Y)

Earlier demos:

- [▶️ Fall 2025 demo video](https://github.com/rishi082000/CSC510-Section2-Group7-Proj3/blob/main/doc/DEMO.mkv) (in the original repo)
- [▶️ Group 5 demo video](https://vimeo.com/1237853833?share=copy&fl=sv&fe=ci)

---

## 📊 Project Poster

Our Project 3 poster: what we inherited, both M0 evals, and what each of the eight milestones measured. Click it for the full-resolution PDF.

<a href="docs/poster/foodseer-proj3-poster.pdf"><img src="docs/poster/foodseer-proj3-poster.png" alt="Food Seer Project 3 poster: 0 unsafe dishes shown on any page, eight milestones, both M0 evals, and links to the code, discussions and walk-through video" width="600"></a>

[📄 Download the poster (PDF)](docs/poster/foodseer-proj3-poster.pdf)

The Fall 2025 team's original poster is [here](https://github.com/rishi082000/CSC510-Section2-Group7-Proj3/blob/main/doc/Section_2_Group_7_Project_3.pdf).

---

## 📚 Case Studies

We have not run a user study, so this section only lists what we measured. Each of these runs in CI or is reproducible from the linked page:

- **Allergy-safe menus:** 609 simulated customers on 101 menus, scored against hand-written ground truth. Every page that lists food shows 0 dishes the customer ruled out, keeps 0.991 of the safe ones, and catches three filters broken on purpose. ([Safe menu eval](docs/safe-menu.md#the-safe-menu-eval-our-m0))
- **AI Assistant:** an adversarial mock model tried to suggest unsafe dishes, and 0 of 9,288 reached a customer. ([Chat safety](docs/chatbot-safety.md))
- **Allergy trace-back:** 500 simulated incidents; recall rose from 0.890 to 0.960. Precision stayed at 0.285, below the 0.70 target, and the reports still say so. ([Spiral review](docs/allergy-trace-back.md#what-the-spiral-review-tried-milestone-1))
- **Weekly meal planner:** checked on 1,000 random menus and allergy profiles. ([Meal planner](docs/meal-planner.md))
- **Live updates:** p95 of 193 ms from commit to client, with 200 streams held open for 5 minutes and none dropped. ([Live updates](docs/live-updates.md))

---

## 🎓 Academic Paper Guidance

The guidance for Food Seer's chat bot was based on the influence on the following academic papers. These papers prompted ethical use and implementation of the chat bot for the best experience for users.

- [The influence of chatbot humour on consumer evaluations of services](https://onlinelibrary.wiley.com/doi/full/10.1111/ijcs.12849). - Hyunju Shin, Isabella Bunosso, Lindsay R. Levine
- [“I Am Here to Assist You Today”: The Role of Entity, Interactivity and Experiential Perceptions in Chatbot Persuasion](https://www.tandfonline.com/doi/abs/10.1080/08838151.2020.1834297?casa_token=w7sm6mnxsvMAAAAA:3MLFEo2kl-5tGra4ProYsyEMoFyJi3MOITlHtuhw8gBd0rTxLLS01ktiG63waepcvlAyx1n_uYZQ). - Carolin Ischen, Theo Araujo, Guda van Noort, Hilde Voorveld, Edith Smit
- [Understanding the impact of control levels over emotion-aware chatbots](https://www.sciencedirect.com/science/article/pii/S0747563221004453?casa_token=1ktZE4ekOqUAAAAA:5he3BwdaB_6WISF7UTxF9v2JO3KJ4eGiI3VbX48doIW7-s_XUhbHgWC0LoYT83UdYyxG8pHlDA). - Ivo Benke, Ulrich Gnewuch, Alexander Maedche 


---

## 🤝 Contribution Guidelines

- Open or pick an [issue](https://github.com/billameen/CSC510-Section1-Group2-Proj3-FoodSeer/issues) first, and branch from `development` (`milestone/N-name` for milestones, `fix/...` for bugs).
- Open the pull request into `development`, not `main`. It needs at least one approval from another team member and green CI. `main` only gets `development` at release time.
- Delete the branch once it's merged.
- Before you push, run the checks in [Code Quality](#-code-quality). Anything that touches allergies, roles or orders also has a safety test you must keep green; [CONTRIBUTING.md](./CONTRIBUTING.md#extending-food-seer-without-breaking-it) lists them.

---

## 📈 Code Coverage

[![codecov](https://codecov.io/gh/billameen/CSC510-Section1-Group2-Proj3-FoodSeer/branch/development/graph/badge.svg)](https://app.codecov.io/gh/billameen/CSC510-Section1-Group2-Proj3-FoodSeer)

Measured on December 1, 2026:

| Suite | Tests | Lines | Branches | How to reproduce |
| :- | -: | -: | -: | :- |
| Backend (JaCoCo) | 1,157 | 95.1% | 88.2% | `cd food-seer-backend && mvn test`; report in `target/site/jacoco/` |
| Frontend (Jest) | 143 | 53.0% | 52.7% | `cd food-seer-frontend && npm test -- --coverage --watchAll=false` |

`mvn test` leaves out the Selenium tests (tagged `e2e`, run with `mvn test -Pe2e`), which drive the running app in a browser. CI uploads both reports to Codecov on every push, so the badge above has the current numbers. The badge is lower than the backend's 95.1% because it is one figure for the backend and frontend together: Codecov adds up the covered lines of both reports, and the frontend's 53.0% pulls the total down.

## 🧹 Code Quality

Each tool runs in CI on every push and pull request and has a badge at the top of this page.

| Kind | Tool | Config | Run it locally |
| :- | :- | :- | :- |
| Style checker | Checkstyle (backend) | [`food-seer-backend/config/checkstyle.xml`](food-seer-backend/config/checkstyle.xml) | `cd food-seer-backend && mvn checkstyle:check` |
| Formatter | Spotless (backend) | `spotless-maven-plugin` in [`pom.xml`](food-seer-backend/pom.xml) | `mvn spotless:check`, fix with `mvn spotless:apply` |
| Formatter | Prettier (frontend) | [`food-seer-frontend/.prettierrc.json`](food-seer-frontend/.prettierrc.json) | `cd food-seer-frontend && npm run format:check`, fix with `npm run format` |
| Syntax checker | ESLint (frontend) | [`food-seer-frontend/.eslintrc.json`](food-seer-frontend/.eslintrc.json) | `cd food-seer-frontend && npm run lint` |
| Mutation testing | PITest (backend) | `pitest-maven` in [`pom.xml`](food-seer-backend/pom.xml) | `cd food-seer-backend && mvn test-compile org.pitest:pitest-maven:mutationCoverage` |

PITest mutates the order lifecycle and live-update classes (`OrderServiceImpl`, `OrderStateMachine`, `DriverStatsImpl`, `OrderEventRecorder`, `OutboxDispatcher`, `StreamTicketService`); the workflow fails below a 90% mutation score. The **Tests** and **Mutation score** badges are read from JSON that CI writes to the `badges` branch on each push to `development`.

---

## 📖 Documentation

| What | Where |
| :- | :- |
| **API reference (generated)**: Javadoc for every backend class, rebuilt from the code on each push to `development` | **[billameen.github.io/CSC510-Section1-Group2-Proj3-FoodSeer](https://billameen.github.io/CSC510-Section1-Group2-Proj3-FoodSeer/)** |
| **Setup, configuration and every API endpoint** | [INSTALL.md](INSTALL.md) |
| **How each feature works, and why**: one page per milestone, each with Why, Try it, API and Code map sections | [`docs/`](docs/) (linked from the milestone table above) |
| **Evaluation run logs**: every spiral-review run, kept as it happened | [`docs/m0-runs/`](docs/m0-runs/), [`docs/safe-menu-eval-runs/`](docs/safe-menu-eval-runs/) |

To build the Javadoc locally: `cd food-seer-backend && mvn javadoc:javadoc`, then open `target/reports/apidocs/index.html`.

---

## 🤖 AI Use Disclosure

We used AI coding assistants on Project 3, and we are saying so here so that graders and future maintainers know which parts to read critically.

**What we used:** Claude Code (Anthropic) and Codex (OpenAI), in the terminal, working inside this repository.

**What it did:**
- **Code review.** It audited the code we inherited and listed what it found, from security holes to allergy filters that did nothing. A person checked each finding against the code before it became a tracked item and a milestone issue.
- **Implementation.** It wrote first drafts of code, tests, eval harnesses and docs for the milestones, one issue at a time.
- **CI and tooling.** It set up the badges, linters, formatters and workflows described in [Code Quality](#-code-quality).

**How a human stayed in charge:**
- The AI never committed, pushed or merged. A team member read every diff, ran the tests, and made each commit themselves, and changes reached `development` only through pull requests.
- Design calls stayed with us. The spiral-review decisions in [`docs/m0-runs/`](docs/m0-runs/) and [`docs/safe-menu-eval-runs/`](docs/safe-menu-eval-runs/) were ours: for example, revising the trace-back precision claim instead of tuning the eval to pass, and leaving the "whey" gap reported instead of hard-coding it.
- Evals were written to catch the AI as well as us: the safe menu eval breaks three filters on purpose to prove it can fail, and the chat eval drives the assistant with an adversarial mock model.

**What we watched for:** code that passes tests without doing the job, invented APIs or numbers, and claims in docs that weren't measured. Every Project 3 number in this README comes from a run we can reproduce.

---

## 🌐 Future Scope

We're excited about the enhancements coming to Food Seer! Here's what's next:

- **Integrate Maps and Live Order Location:**
  Incorporate real-time location tracking that could help customers stay informed about where their order is and provide admins with clearer delivery visibility.

- **Introduce Driver Ratings:**
  Allow both admins and customers to rate drivers on delivery time, service quality, and overall experience could help maintain a reliable and professional delivery ecosystem.

- **Support Multi-Order Pickup for Nearby Deliveries:**
   Give drivers the option to accept multiple orders within close proximity might streamline delivery routes and reduce wait times. 

- **Voice-Enabled Chat Experience:**  
  Add speech-to-text and text-to-speech so users can talk to the chatbot like a real waiter and receive spoken, natural meal recommendations — making the experience hands-free and more conversational.

---

## 🙌 Contributors
A heartfelt thank you to our contributors who made this project possible:

**Group #13**

- [Justin Kuethe](https://github.com/NovaCorz) - jrkuethe  
- [Chase Goins](https://github.com/jcgoins2) - jcgoins2  
- [Andrew Parr](https://github.com/afluffybunny15) - aaparr  
- [Mukul Sauhta](https://github.com/muksaw) - msauhta2

**Group #7(Section 2)**

- [Rishi Senthil Kumar](https://github.com/Rish1SK) - rsenthi  
- [Rishabh Ravi Kumar](https://github.com/rishi082000)- rishabh 
- [Jagadeshwar Muthukumaran](https://github.com/Jagadesh001ops) - jmuthuk  
- [Krisha Darji](https://github.com/KrishaDarji) - kdarji


**Group #5**

- [Demaris Ghide](https://github.com/DemarisKeleta) - gdemarisk
- [Neelan](https://github.com/neelansp)
- [Tierra Ingram](https://github.com/Tringram1)

**Group #2 (Section 1)**

- [billameen](https://github.com/billameen)
- [Siddhant Joshi](https://github.com/sidjoshi29) - sidjoshi29
- [Shaan Chandra](https://github.com/rectangle-man) - rectangle-man

---

## 🙏 Acknowledgements
We extend our heartfelt thanks to Professor Dr. Timothy Menzies for his invaluable guidance in shaping our understanding of effective Software Engineering practices. We’re also deeply grateful to the teaching assistants for their consistent support and encouragement throughout the project.

---

## 💡 Feedback
Your input matters to us! If you have ideas for enhancements or new features, feel free to open an issue or submit a pull request. Thoughtful feedback from contributors like you helps us improve and evolve.

## 💬 Chat with us

Questions, ideas or trouble setting up? Ask in **[GitHub Discussions](https://github.com/billameen/CSC510-Section1-Group2-Proj3-FoodSeer/discussions)**, our team's chat channel. Bugs go in [Issues](https://github.com/billameen/CSC510-Section1-Group2-Proj3-FoodSeer/issues).

---

## Governance Model

Food Seer is maintained as an open-source project by its core development team.  
Project decisions — including new features, bug fixes, and roadmap updates — are made collaboratively through discussion and consensus among contributors.

While we do not currently have a formal governance structure, our guiding principles are:

- **Transparency:** All changes are proposed and reviewed publicly through GitHub pull requests.  
- **Collaboration:** Contributions are encouraged from all team members and external participants.  
- **Consensus-based Decision-Making:** Updates and feature changes are approved when all active contributors agree on the direction.  
- **Future Growth:** As the project expands and attracts more contributors, we plan to introduce a clearer governance model outlining maintainer roles, voting processes, and long-term project stewardship.

This approach ensures Food Seer remains both open and adaptable while maintaining high standards for code quality and collaboration.

---

## 🔔 Notifications

Users can subscribe to notifications to track changes to the Food Seer repository.  
To follow updates, visit the repo and click:

**Watch → All Activity**

This sends alerts for code updates, pull requests, issues, releases, and discussions.

---

## 📅 Funding Information

### Funding & Support
This project is **self-developed and unfunded**, created as part of academic coursework.  
- No external financial sponsors  
- Maintained by the student development team  
- Future support may include community contributions or academic extensions  

---

## 📎 Recommended Citation

Cite the version you used. GitHub's **Cite this repository** button (top right of the repo page) reads [`CITATION.cff`](CITATION.cff), which lists every team that built Food Seer, and the DOI badge at the top links to the archived release on Zenodo.

**APA Format**
> billameen, Joshi, S., Chandra, S., Keleta, D., Neelan, Ingram, T., Kuethe, J., Goins, C., Parr, A., Sauhta, M., Senthil Kumar, R., Ravi Kumar, R., Muthukumaran, J., & Darji, K. (2026). *Food Seer: Smart Meal Recommendation System* [Computer software]. GitHub. https://github.com/billameen/CSC510-Section1-Group2-Proj3-FoodSeer

**BibTeX**
```bibtex
@software{foodseer2026,
  author    = {billameen and Joshi, Siddhant and Chandra, Shaan and Keleta, Demaris and {Neelan} and Ingram, Tierra and Kuethe, Justin and Goins, Chase and Parr, Andrew and Sauhta, Mukul and Senthil Kumar, Rishi and Ravi Kumar, Rishabh and Muthukumaran, Jagadeshwar and Darji, Krisha},
  title     = {Food Seer: Smart Meal Recommendation System},
  year      = {2026},
  publisher = {GitHub},
  url       = {https://github.com/billameen/CSC510-Section1-Group2-Proj3-FoodSeer},
}
```

The Fall 2025 original is at https://github.com/rishi082000/CSC510-Section2-Group7-Proj3.

---

## ⚠️ Disclaimer
Food Seer is designed as a smart recommendation system for restaurant delivery services. All meal recommendations are suggestions based on user input and preferences. Individual dietary needs, allergies, and health conditions should always be considered when making food choices. We are not responsible for any adverse reactions or health issues that may arise from following our recommendations.
