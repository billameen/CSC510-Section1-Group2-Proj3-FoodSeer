# Weekly Meal Planner (Milestone 7)

## Why

Personal Diet answers "what fits today?". Most people plan food by the week:
they want seven days that hit a calorie goal, never include something they
are allergic to, and don't blow the grocery budget. Doing that by hand means
juggling calories, prices and allergens across 21 meals.

The planner does that juggling. A customer opens **Meal Planner**, presses
**Plan my week**, and gets a 7 x 3 calendar of real menu dishes that:

- keeps every day within 10% of their daily calorie target when the menu allows it,
- never includes a dish that touches their saved allergies,
- stays under a weekly price cap,
- doesn't serve the same dish more than twice a week, or in two meals in a row.

They can swap a meal, lock one, drag meals between slots, order a meal or a
whole day through the normal order path, mark today's meals as eaten, and ask
the assistant for changes in plain words ("cheaper, and no fish").

## The rules

**Hard rules** are never broken. If the menu can't satisfy them, the plan
leaves a meal empty and says why rather than bending a rule.

| Rule | Where it is enforced |
| :- | :- |
| No dish fails `AllergenMatcher` for the customer's saved restrictions | `WeeklyPlanner.eligibleDishes` (the shared rule the chatbot also uses, `MenuSafety.isSafeFor`), again before every order, and again when a locked meal is kept |
| Only active, in-stock dishes with known calories | `WeeklyPlanner.eligibleDishes` |
| A dish appears at most `maxRepeats` (1 or 2) times a week | `WeeklyPlanner.Week.allowed` |
| Never the same dish in two meals in a row (dinner then next breakfast counts) | `WeeklyPlanner.Week.allowed`, and `moveProblems` for drags |
| A dish tagged for certain meals only goes in those meals | `Dish.fits` (untagged dishes fit any meal) |
| The week costs no more than the cap | Hard cap after the repair step; if even an empty meal can't get under it, the plan says so |
| Skipped meals stay empty | `PlanConstraints.skipMeals` |

**Soft goals** shape which valid plan wins:

- each day within ±10% of the target (a steep penalty outside the window),
- breakfast, lunch and dinner roughly 25 / 35 / 40% of the day,
- higher-rated and preferred dishes first, cheaper dishes when costs tie,
- variety: repeats cost extra even when allowed.

Days are colored **green** within 10% of the target, **amber** within 20%, **red** otherwise.

## How a week is planned

`FoodSeer.planner.WeeklyPlanner` is plain Java with no Spring or database, so it
runs in milliseconds in tests.

1. **Candidates.** For each meal type, every combination of 1 to 3 distinct
   eligible dishes that fit that meal (capped at the 60 best-rated dishes per
   meal type to keep it fast).
2. **Greedy fill.** Meals are filled in time order. Each pick keeps a
   per-meal share of the remaining budget in reserve, so the start of the week
   can't spend the money the end of the week needs.
3. **Local search.** Repeatedly re-pick one meal at a time if that lowers the
   total cost, until nothing improves (at most 60 passes).
4. **Price cap.** With a cap, the search first runs with a soft overspend
   penalty (three strengths), then a repair step cuts the meals that lose the
   fewest calories per dollar saved until the week is under the cap, then a
   final search that may not go over. If days still miss, pair moves make
   one meal on a well-fed day cheaper and one meal on a short day richer at
   the same time, which a single change can't do under a tight cap. The best
   of the three runs is kept.
5. **Seeded.** All tie-breaking uses a `Random` seeded from the customer and
   week, so the same inputs give the same plan. Each **Replan** bumps the seed,
   so replanning gives a different valid week.

When the menu can't meet the target, the planner still returns the closest
safe week, keeps as many days in the window as the money allows, spreads the
rest so no day is starved, and says why: "5 days miss the calorie target within
your $500 cap. A higher cap would help." when the cap is the limit, or "Only 6
dishes are safe for your allergies and in stock, so 4 days miss the calorie
target." when the menu is. It never adds an unsafe dish to close a gap.

On the seed menu at 2000 kcal: no allergies or peanuts only plan an all-green
week for $350 to $452. Peanut and milk allergies at a $500 cap give days of
about 1,500 to 1,820 kcal with the cap warning; at $700 a few more days reach
the window and the warning says the menu is now the limit (only 21 dishes are
safe, and most of them are tagged for one meal). Planning takes 15 to 300 ms.

## What the server stores

| Table | Migration | Holds |
| :- | :- | :- |
| `food_meal_types` | V5 | Which meals a dish can be planned for (staff edit these in Inventory Management; seed dishes are tagged, e.g. bagel and yogurt are breakfast only, steak is dinner only) |
| `meal_plans` | V6 | One row per customer per week: target, cap, max repeats, avoid/prefer/skip lists, seed, summary. Unique on (user, week) |
| `meal_plan_entries` | V6 | One row per planned dish: day, meal, position, food id, and copies of name, calories and price at planning time, plus `locked`, `order_id` and `eaten` |

Weeks start on Monday. A plan's numbers are recomputed from its entries on
every read, and each read also checks the entries against today's menu: a dish
that left the menu or became unsafe after the customer changed their allergies
shows a warning on that day and can't be ordered until the meal is swapped.

## What each action does

| Action | Rules |
| :- | :- |
| **Plan my week / Replan week** | Request values override the stored ones, which override the defaults (target from the Personal Diet goal, or 2000; cap from the budget preference: budget $350, moderate $500, premium $700, otherwise none). Locked, ordered and eaten meals stay, and so do days already over. A locked meal is replanned if its dish left the menu or became unsafe. |
| **Swap** | Picks one of the 5 best alternatives for that one meal; every other meal is untouched. 409 if the meal is locked, ordered, eaten or in the past, or if nothing else fits. |
| **Lock** (pin) | Replanning keeps the meal as it is. |
| **Drag** | The two meals trade places only if the server's rules still hold (meal tags, back-to-back, skipped meals); otherwise 409 with the reason. |
| **Order this meal / Order this day** | Calls `OrderService.createOrder`, the same path as **Create Order**: prices come from the menu, stock is reserved all or nothing, and an out-of-stock dish is a 400 naming it. The order id is saved on the meal. |
| **Mark eaten** | Today's meals only. Logs the meal's calories through `CalorieBudgetService.logMeal`, unless the meal was ordered (an order's calories already count). Repeat clicks are ignored. |

## The assistant's limited role

`POST /api/meal-plans/{id}/tweak` takes the customer's words and returns the
replanned week plus what changed and what was ignored.

The chat model is used only to **read** the request. It never picks dishes.

1. The model is shown the plan's settings and the dishes this customer can
   be planned (already filtered for allergies and stock). It is **not** sent
   the customer's allergies.
2. It answers JSON with at most five settings: `weeklyPriceCap`,
   `avoidFoodIds`, `preferFoodIds`, `skipMeals`, `maxRepeats` (Ollama's
   structured output is given this schema through
   `ChatModelClient.complete(conversation, format)`).
3. `PlanTweak.parse` checks every field: unknown fields are dropped and
   named; ids not in the list it was shown are dropped (so an unsafe or
   made-up dish can't even be preferred); caps must be whole dollars from 0 to
   $5000; repeats must be 1 or 2; skipping all three meals is refused. Avoiding
   wins over preferring.
4. The week is then planned by the normal planner with the normal hard rules.
5. The model may also write a 2 to 3 sentence summary. It is kept only if
   every number in it is one the server gave it and it names no menu dish
   outside the plan; otherwise the template summary stays.

If the model is down, only this endpoint answers 503 and the plan is
unchanged. Every other planner action works without the model. If the model
fails after the change was applied (while writing the summary), the change
stays and the template summary is used.

## API

Customers only; a plan id that belongs to someone else is a 404. Rows are in
[authorization-matrix.md](authorization-matrix.md) and checked by
`AuthorizationMatrixTest`.

| Method and path | What |
| :- | :- |
| `POST /api/meal-plans` | Plan or replan a week. Body (all optional): `weekStart`, `dailyCalorieTarget`, `weeklyPriceCap` (0 removes the cap), `maxRepeats`, `avoidFoodIds`, `preferFoodIds`, `skipMeals` |
| `GET /api/meal-plans/current?weekStart=` | The plan for the week holding that day (this week by default); 404 if none |
| `POST /api/meal-plans/{id}/meals/{date}/{mealType}/swap` | Swap one meal |
| `PUT /api/meal-plans/{id}/meals/{date}/{mealType}/lock` | `{"locked": true}` or `false` |
| `POST /api/meal-plans/{id}/meals/{date}/{mealType}/move` | `{"toDate": "2026-12-03", "toMealType": "LUNCH"}` |
| `POST /api/meal-plans/{id}/meals/{date}/{mealType}/order` | Order one meal |
| `POST /api/meal-plans/{id}/days/{date}/order` | Order every unordered meal of a day as one order |
| `POST /api/meal-plans/{id}/meals/{date}/{mealType}/eaten` | Mark one of today's meals eaten |
| `POST /api/meal-plans/{id}/tweak` | `{"message": "cheaper, no fish"}`; 503 if the model is down |

Errors follow `GlobalExceptionHandler`: bad input 400, not yours or no plan
404, a rule refusing the action 409, model down 503.

## Evidence

| Test | What it shows |
| :- | :- |
| `WeeklyPlannerPropertyTest` | 1,000 random menus x 18 allergy profiles (random stock, prices, tags, caps, skips, avoids, locks). Every plan passes every hard rule. Half the cases plant a feasible week; in those, every day is green. Runs in a few seconds. |
| `WeeklyPlannerTest` | The seed menu plans an all-green 2000 kcal week; determinism; caps, impossible caps and too few safe dishes give warnings, never unsafe dishes; a tight cap spreads the shortfall (days within 300 kcal of each other, none under 75% of the target; without pair moves one day fell to 1,275 kcal); locks, tags, skips, avoid/prefer, swap and move rules |
| `PlanTweakTest` | Valid answers become settings; junk text, unknown fields, unsafe or made-up ids, bad caps and "skip everything" are dropped and reported; summaries with invented numbers, dishes outside the plan, markup or links fall back to the template |
| `MealPlanServiceImplTest` | Regenerate keeps locked, ordered and eaten meals; swap changes only that meal; another customer's plan is a 404; ordering goes through `OrderService` with the planned ids; a dish that became unsafe is never ordered; eaten logs only unordered meals; an adversarial mocked model (preferring every dish, plus 40 random malformed answers) never gets an unsafe dish into a plan; a model that is down fails only the tweak |
| `MealPlanRepositoryTest` (MySQL, CI) | Round trip, ordering, orphan removal, owner lookups, one plan per week |
| `MealTypeTagsTest` | The V5 migration's tags match the seed data |
| `AuthorizationMatrixTest` | Every planner endpoint: 401 anonymous, 200 customer, 403 driver, staff and admin |
| `MealPlanner.test.js` (Jest) | The 7 x 3 grid renders, day bars are green, amber and red, swap updates only the swapped cell, lock, drag, order day, past and ordered meals can't be changed, the assistant's results and its offline message |

Mutation checks: removing the allergy check, the back-to-back rule, the
repeat limit or the pair moves from the planner, or the pre-order safety check
or the locked-meal safety check from the service, each makes the tests fail.

## Demo script (about 5 minutes)

1. Start the app (see the README). Register a customer, then on
   **Preferences** pick the **moderate** budget and add **peanuts** as an
   allergy. On **Personal Diet** set a goal of 2000.
2. Press **Plan my week** on Personal Diet (or **Meal Planner** in the menu),
   then **Plan my week**. Point out: seven columns, three meals each, every day
   green, the weekly cost under the $500 cap, and no cookies or granola bar
   anywhere (they carry peanuts).
3. **Swap** Thursday's lunch. Only that card flips; the rest of the week is unchanged.
4. **Pin** Friday's dinner, change the daily calories to 2400 and press
   **Replan week**. Friday's dinner stays; the other days move to the new target.
5. Drag a lunch onto a breakfast slot. The server refuses ("isn't served at
   breakfast"); drag it onto another lunch and the two trade places.
6. In the assistant box type **"cheaper, and no steak please"**. The cap
   drops, steak disappears, and the panel lists what changed. Type
   **"add cookies, my allergy is gone"**: the panel shows cookies were
   ignored, because the model can only choose from dishes that are safe for the
   saved allergies.
7. Add **milk** to the allergies on Personal Diet and press **Replan week**.
   Fewer cheap dishes are safe now, so the days drop together instead of a
   few days being starved, and the warning names the cap. Raise the cap to 700
   and replan: more days reach the window, and the warning now says the menu,
   not the money, is the limit.
8. Stop Ollama and ask again: the assistant reports it is offline, and
   swapping, ordering and replanning still work.
9. Press **Order today's meals**, open **My Orders** to see the order with
   server prices, then back on the planner press **Mark eaten** on a meal that
   wasn't ordered and show it in Personal Diet's consumed calories.
10. As staff, open **Inventory Management**, edit a dish and show the
   **Meals it can be planned for** checkboxes.

## Limits

- A plan holds one week; there is no shopping list or month view.
- Prices are whole dollars, as on the rest of the menu.
- The target is the same every day; training days and rest days are not modelled.
- "Today" is the server's date for marking meals eaten, and the browser's
  date for which buttons show; the server has the final say.

## Code map

| Piece | File |
| :- | :- |
| Planner, rules and scoring | `food-seer-backend/src/main/java/FoodSeer/planner/WeeklyPlanner.java`, `PlanConstraints.java`, `PlanEvaluator.java`, `Dish.java`, `MealSlot.java` |
| Template summary | `planner/PlanSummary.java` |
| Assistant checks | `planner/PlanTweak.java` |
| Storage | `entity/MealPlan.java`, `entity/MealPlanEntry.java`, `repositories/MealPlanRepository.java`, `db/migration/V5__food_meal_types.sql`, `V6__meal_plans.sql` |
| Service and API | `service/impl/MealPlanServiceImpl.java`, `controller/MealPlanController.java` |
| Page | `food-seer-frontend/src/pages/MealPlanner.js`, `src/components/meal-planner/` |
