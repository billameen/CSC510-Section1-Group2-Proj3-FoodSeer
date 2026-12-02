# Safe Menu: one allergy check for every page (Milestone 1b)

## Why

Before this milestone, every page that listed food decided for itself whether
a dish was safe, in the browser, and the answers disagreed:

| Page | What it did | Result for a customer who saved "peanuts, vegan" |
| :- | :- | :- |
| Quiz | Read `user.preferences`, which never existed | Filtered nothing (ALG-01) |
| Recommendations | Compared tag and restriction with `===` | "peanuts" did not hide a PEANUT dish, "vegan" hid nothing (ALG-02) |
| Personal Diet | Its own copy of the `===` filter, over a server list that ignored allergies | Same as above (ALG-05) |
| Pantry pairing | Its own alias table (`GLUTEN` mapped to `WHEAT`) | No diets, no plurals (ALG-03) |
| AI assistant, meal planner | The backend `AllergenMatcher` | Correct, so the assistant and the pages disagreed |

Premium was also capped at $35 on the pages (REC-01), and the server stored
any budget text it was sent (REC-02).

Now the server decides, with one rule, and the pages only show what it sends.

## The rule

`food-seer-backend/src/main/java/FoodSeer/service/MenuSafety.java` is the only
place that answers "may this customer be offered this?":

| Method | Answers |
| :- | :- |
| `isSafeFor(food, restrictions)` | Does any of the dish's tags touch the customer's saved restrictions? Uses `AllergenMatcher.restrictionsAffectedBy` for each tag, so plurals ("peanuts" vs PEANUT), groups ("nuts" covers PEANUTS and TREE-NUTS, "gluten" covers WHEAT), phrases ("lactose intolerant", "allergic to peanuts") and diets count |
| `tagsSafeFor(tags, restrictions)` | The same check for something that is not a menu dish, such as a pantry recipe |
| `isInStock(food)` | Active, with at least one left |
| `whyHidden(food, restrictions, tier)` | `ALLERGEN`, `OUT_OF_STOCK`, `OVER_BUDGET`, or `null` to show it. Checked in that order, so each hidden dish is counted once, under the reason a customer most needs to hear |

**Diets** are expanded on the customer's side only (`AllergenMatcher.DIETS`):

- `VEGETARIAN` rules out MEAT, POULTRY, FISH and SHELLFISH.
- `VEGAN` rules out everything VEGETARIAN does, plus MILK and EGG.

A dish *tagged* VEGAN is not hidden from a vegan, or from someone avoiding milk.

**Budget tiers** are `FoodSeer/constant/BudgetTier.java`:

| Tier | Highest dish price | Meal planner weekly cap |
| :- | :- | :- |
| `budget` | $10 | $350 |
| `moderate` | $20 | $500 |
| `premium` | any | $700 |
| `no-limit` | any | none |

`PUT /api/users/me/preferences` rejects any other value with a 400. It accepts
any case, and spaces or underscores for the hyphen. `V7__normalize_cost_preference.sql` moved older saved
values onto these names (for example `LOW` became `budget`) and cleared
anything else. A value that still isn't a tier means no limit.

## Who uses it

| Caller | Uses |
| :- | :- |
| `GET /api/foods/safe` (`SafeMenuServiceImpl.getSafeMenuFor`) | `whyHidden` |
| `POST /api/foods/safe/check` (`SafeMenuServiceImpl.checkTags`) | `tagsSafeFor` |
| `GET /api/foods/withinCalorieBudget` (`CalorieBudgetServiceImpl`) | `isSafeFor`, before the calorie check |
| AI assistant (`ChatSafetyFilter`, `ChatServiceImpl`) | `isSafeFor`, `isInStock` |
| Meal planner (`WeeklyPlanner`, `MealPlanServiceImpl`) | `isSafeFor`, `isInStock` |

| Page | Calls | Does no allergy check of its own |
| :- | :- | :- |
| Quiz | `GET /api/foods/safe`, then ranks by the quiz answers | ✅ |
| Recommendations | `GET /api/foods/safe` | ✅ |
| Personal Diet | `GET /api/foods/withinCalorieBudget` | ✅ |
| Create Order, pantry pairing | `POST /api/foods/safe/check` | ✅ |

## API

Both endpoints are for customers only (`401` signed out, `403` for drivers,
staff and admins) and use the caller's own saved preferences. See
[authorization-matrix.md](authorization-matrix.md).

**`GET /api/foods/safe`**: the active menu with the caller's restrictions,
budget tier and stock applied.

```json
{
  "foods": [ { "id": 1, "foodName": "COFFEE", "price": 3, "allergies": ["CAFFEINE"], "...": "..." } ],
  "menuSize": 31,
  "hiddenForAllergens": 18,
  "hiddenOutOfStock": 0,
  "hiddenOverBudget": 0,
  "costPreference": "no-limit",
  "dietaryRestrictions": "peanuts, vegan"
}
```

`foods` plus the three hidden counts always add up to `menuSize`. On the seeded
menu, "peanuts, vegan" sees 13 of 31 dishes.

**`POST /api/foods/safe/check`**: which of the sent items touch the caller's
restrictions. The keys are ids the client chooses; 1 to 100 items per call.

```json
{ "1": ["EGGS", "MUSTARD"], "2": ["MILK", "DAIRY", "LACTOSE"], "3": [] }
```

```json
{ "unsafe": ["2"] }
```

`GET /api/foods` is unchanged: it is the whole menu, which staff and the
inventory page need.

## How we know the pages agree

| Check | Where |
| :- | :- |
| The assistant's filter and the safe menu give the same answer for every seeded dish, for 17 restriction profiles (with 3 dishes sold out). Breaking the safe menu on purpose made 15 of 18 cases fail | `SafeMenuAgreesWithChatTest` |
| On the real seeded menu, "peanuts, vegan" gets exactly 13 named dishes, none tagged with a peanut or animal allergen, and Personal Diet's list is the same 13 | `FoodControllerTest` (`testSafeMenu_*`, `testWithinCalorieBudget_peanutsAndVegan_*`) |
| Each hidden reason, premium sees the $35 dishes, an old `LOW` value means no limit, recipe tags | `MenuSafetyTest`, `SafeMenuServiceImplTest`, `BudgetTierTest` |
| Each page shows what the server sends, even a dish a browser filter would have hidden, so there is no second rule to disagree | `Quiz.test.js`, `Recommendations.test.js`, `PersonalDiet.test.js`, `PantryPairing.test.js` |
| A customer who ticks Vegan and Peanuts in the real Preferences quiz sees 13 cards and no milk, meat, fish or peanut dish | `RecommendationsPageTest.testVeganAndPeanutsHideAnimalAndPeanutDishes` (Selenium) |
| Use Case #14 against a live backend: plurals, categories and premium now pass | `proj1/tests/test_food_recommendation_pytest.py` |

## Try it

1. Log in as a customer and open **Preferences**. Tick **Vegan** and **Peanuts**, then pick **No Limit**.
2. **Recommendations** shows 13 dishes and "Hidden: 18 for your allergies or diet."
3. Take the **Quiz**: nothing with milk, eggs, meat, fish or peanuts is suggested, and the footer says "(18 dishes hidden)".
4. **Personal Diet** (with a calorie goal set) leaves out the same 18 dishes and says so. Untick Vegan and the page says to save first; after **Save Allergies** the list grows.
5. Add a **CHICKEN WRAP** to the cart on **Create Order**: the Garlic Yogurt Dip pairing is not offered.

## The safe menu eval (our M0)

The Project 3 spec asks each team for "one new M0 claim for your delta". The
inherited M0 (`M0TraceEval`, trace-back) is Group 5's; it still runs, and
Milestone 1 took it through a spiral review. This is ours (#22).

**Hypothesis.** Most of what we added (M1, M1b, M4, M7) bets on one thing:
Food Seer can personalize every list it shows a customer without ever showing
them a dish they are allergic to, and without hiding so much that the menu
becomes useless. If that is false, an allergy-aware food app has no reason to
exist.

**Claim.**

| Metric | Threshold | Baseline |
| :- | :- | :- |
| Unsafe exposures: a (customer, page, menu, dish) where the page shows a dish containing something the customer ruled out | **0** on every page | B0: the same page with no allergy check. B1: the code we inherited |
| Safe retention: the truly safe dishes a page shows the customer ÷ the truly safe dishes it shows the same customer with nothing saved | **≥ 0.95** on every page | B0 = 1.00 |
| Beats the inherited code | fewer unsafe exposures than B1 on every page that existed then | B1 |

Retention compares each page with itself, so its budget, stock and calorie
rules cancel out and only the allergy check is measured. It also means a page
cannot pass by hiding everything.

**What it covers.** The claim covers everything a customer can save: every
allergen checkbox `DataInitializer` seeds, VEGAN and VEGETARIAN, and free-text
ways of saying them ("peanut allergy", "dairy-free", "celiac", "seafood"). Free
text is in scope because Personal Diet has a free-text box ("Don't see your
allergy above? Add it here") and the preferences API stores any string.
Ingredient names ("whey", "edamame", "semolina") are measured and reported but
not asserted: they are the known gap below.

**Instrument.** `food-seer-backend/src/test/java/FoodSeer/eval/SafeMenuEval.java`
drives the real server code for five pages, with only the repositories mocked:

| Page | Server code | Shown means |
| :- | :- | :- |
| Safe menu (Quiz, Recommendations) | `SafeMenuServiceImpl.getSafeMenuFor` | the dishes returned |
| Calorie list (Personal Diet) | `CalorieBudgetServiceImpl.getRecommendedFoodsFor` | the dishes returned |
| Pantry pairing | `SafeMenuServiceImpl.checkTags`, on the 16 real recipes read from `pantryRecipes.js` | the recipes not flagged |
| AI assistant | `ChatServiceImpl`, against a model that suggests every dish | the menu sent to the model, plus the cards |
| Weekly meal planner | `WeeklyPlanner.eligibleDishes` and `plan` | the dishes it may use, plus a planned week (seed menu only) |

- **Customers.** 609 simulated customers (`SafeMenuEvalProfiles`): the 17
  `ChatSafetyEval` profiles, one customer per phrase (92 phrases), and 500
  random customers with 0 to 4 phrases in mixed case and a random budget tier.
- **Menus.** Each customer runs on the seed menu and 100 random menus (random
  tags, prices and stock).
- **Seeds and order.** Everything is seeded, so every run gives byte-identical
  reports.
- **The phrase list was committed before the eval first ran** (`e8bf691`).

**Ground truth.** It is written by hand and never calls `AllergenMatcher` or
`MenuSafety`. One table says what substance each tag means, and the phrase
list says what each phrase rules out. A matcher mistake therefore shows up as
a failure instead of agreeing with itself.

**Baseline B1.** `InheritedFilters` ports each page's filter from the fork
point (`9bde2b8`) to Java, citing the old file and lines:

- the Quiz that read `user.preferences` and filtered nothing
- the exact-match Recommendations and Personal Diet filters
- the pantry alias table
- the assistant that sent the whole menu to the model

**Can it fail?** Yes. Its first run failed (below). It also catches three filters
broken on purpose in test code (`BrokenPage`). A broken filter counts as
caught only if it keeps fewer than 0.95 of safe dishes, or leaks through a
phrase that leaks nothing in the real code. That way the phrases the real
code already misses cannot hide a broken filter.

| Broken on purpose | Unsafe shown | Safe retention | Caught by |
| :- | -: | -: | :- |
| Safe menu drops VEGAN and VEGETARIAN before the check | 4,697 | 0.991 | 5 diet phrases newly leak |
| Safe menu hides every tagged dish once anything is saved | 0 | 0.554 | retention |
| Calorie list without its allergy check (the server before M1b) | 36,318 | 1.000 | 61 phrases newly leak |

The second row is why retention is part of the claim. Hiding almost everything
gives 0 unsafe dishes, even for "celiac".

### First result: FAIL

Full report: [`safe-menu-eval-runs/01-first-run.md`](safe-menu-eval-runs/01-first-run.md).

| Page | Unsafe, inherited (B1) | Unsafe, no check (B0) | Unsafe, now | Safe retention |
| :- | -: | -: | -: | -: |
| Safe menu (Quiz / Recommendations) | 312,883 / 170,490 | 207,064 | **6,874** | 0.991 |
| Calorie list (Personal Diet) | 216,089 | 312,883 | **10,562** | 0.991 |
| Pantry pairing | 672 | 933 | **19** | 1.000 |
| AI assistant | 312,883 | 266,610 | **8,968** | 0.991 |
| Weekly meal planner | did not exist | 266,610 | **8,968** | 0.991 |

B1 can be higher than B0. The old Quiz and assistant also ignored stock and
budget, so they showed more dishes of every kind.

- **Checkboxes and diets.** Every one is at 0 unsafe dishes on every page.
  With checkboxes alone, the claim would pass.
- **Against the inherited code.** Every page shows 95-98% fewer unsafe dishes
  than before.
- **Why it fails.** Every unsafe dish left comes from two free-text words.
  "celiac" leaks 22,828 and "seafood" leaks 12,563. `AllergenMatcher` has no
  entry for either: GLUTEN covers WHEAT, BARLEY and RYE, and FISH and
  SHELLFISH are groups, but nothing maps "celiac" or "seafood" to them.
- **Why it matters.** These are exactly the words someone types when their
  allergy is not in the checkbox list. The page saves the word and shows it
  as a chip, so the customer has no way to tell it is being ignored.
- **Over-filtering (within the claim).** "chicken", "pork", "beef" and "no red
  meat" hide a few safe dishes, because a dish tagged MEAT could be any meat.
  Retention stays at 0.991.

### Spiral review and second result: PASS

The review is recorded on
[#22](https://github.com/billameen/CSC510-Section1-Group2-Proj3-FoodSeer/issues/22).
It weighed three options:

- **Persevere:** teach the matcher the two words.
- **Re-plan:** remove the free-text box, or warn when a typed word is not
  recognized.
- **Descope:** claim checkboxes and diets only. This was rejected, because it
  would pass only by leaving out the one input path that fails.

**Decision: persevere.** These are general allergy terms, not eval artifacts.

**The fix** changes only `AllergenMatcher` (`5fec091`). Nothing in the eval
changed.

- **"seafood"** is now a group: every fish and shellfish. This works on both
  sides, so a dish tagged SEAFOOD counts too.
- **"celiac" and "coeliac"** rule out gluten on the customer's side only, like
  a diet. A condition describes a person, not a dish, so a CELIAC-FRIENDLY dish
  is no longer hidden from a celiac. Before the fix, "celiac" matched that tag
  and nothing with gluten.
- **Tests:** five new `AllergenMatcherTest` tests. Four of them failed on the
  old code.

Full report:
[`safe-menu-eval-runs/02-celiac-and-seafood.md`](safe-menu-eval-runs/02-celiac-and-seafood.md).

| Page | Unsafe, inherited (B1) | Unsafe, first run | Unsafe, after the fix | Safe retention |
| :- | -: | -: | -: | -: |
| Safe menu (Quiz / Recommendations) | 312,883 / 170,490 | 6,874 | **0** | 0.991 |
| Calorie list (Personal Diet) | 216,089 | 10,562 | **0** | 0.991 |
| Pantry pairing | 672 | 19 | **0** | 1.000 |
| AI assistant | 312,883 | 8,968 | **0** | 0.991 |
| Weekly meal planner | did not exist | 8,968 | **0** | 0.991 |

- **Nothing safe was hidden.** Retention did not move.
- **The eval can still fail.** It still catches all three broken filters.
  "Drops diets" now leaks 3,806 dishes instead of 4,697, because "celiac" no
  longer leaks alongside it.
- **The other evals did not move.** They share the matcher, so they were rerun:
  - the trace-back M0 report is byte-identical to
    [run 12](m0-runs/12-diet-expansion.md)
  - the chat safety eval still has 0 violations in 2,160 responses

**The risk we accept.**

- **The next unknown category word would leak the same way.** The eval covers
  only the 92 phrases written before its first run. A word nobody thought of
  would still match only itself.
- **Ingredient names still leak.** Thirteen names (semolina, edamame, cheese,
  tofu, casein, whey and others) are measured but not part of the claim. See
  below.

```
cd food-seer-backend
mvn -Dtest=SafeMenuEval test
cat target/safe-menu-eval/safe-menu-report.md
```

It takes about 75 seconds and needs JDK 21. In CI it runs as **Safe Menu
Eval**, and the report appears in the job summary.

## What this does not cover

- **Ingredient names.** The matcher knows allergen names, not every ingredient
  that contains one. "milk" does not hide a dish tagged only WHEY, and "soy"
  does not hide one tagged only EDAMAME. Two skipped tests in
  `AllergenMatcherTest` record this. The safe menu eval measures it from the
  customer's side too: a customer who saves "whey", "semolina" or "tofu"
  instead of the allergen is not protected.
- **Dishes are only as safe as their tags.** An untagged dish is shown to everyone.
- **Create Order's own menu** still lists every in-stock dish from
  `GET /api/foods`, with each dish's allergens printed in red. It was out of
  scope for this milestone; only its pantry pairing suggestions are checked.
- **Pantry recipes** live in the frontend, so the server checks the tags the
  page sends. That decides only what that customer's own page shows.

## Code map

| Piece | File |
| :- | :- |
| The rule | `food-seer-backend/src/main/java/FoodSeer/service/MenuSafety.java` |
| Allergen and diet matching | `food-seer-backend/src/main/java/FoodSeer/service/AllergenMatcher.java` |
| Budget tiers | `food-seer-backend/src/main/java/FoodSeer/constant/BudgetTier.java`, `db/migration/V7__normalize_cost_preference.sql` |
| Safe menu and recipe check | `service/SafeMenuService.java`, `service/impl/SafeMenuServiceImpl.java`, `dto/SafeMenuDto.java`, `dto/SafetyCheckDto.java` |
| Endpoints | `controller/FoodController.java` (`/safe`, `/safe/check`, `/withinCalorieBudget`) |
| Frontend calls | `getSafeFoods`, `checkRecipeSafety` in `food-seer-frontend/src/services/api.js` |
| Diet and budget options | `DIET_OPTIONS` in `src/components/allergyOptions.js`, `BUDGET_OPTIONS` in `src/components/BudgetQuestion.js` |
| Safe menu eval (our M0) | `food-seer-backend/src/test/java/FoodSeer/eval/SafeMenuEval.java`, `SafeMenuEvalProfiles.java`, `InheritedFilters.java`, `.github/workflows/safe-menu-eval.yml`, runs in `docs/safe-menu-eval-runs/` |
