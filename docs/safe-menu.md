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

## What this does not cover

- **Ingredient names.** The matcher knows allergen names, not every ingredient
  that contains one. "milk" does not hide a dish tagged only WHEY, and "soy"
  does not hide one tagged only EDAMAME. Two skipped tests in
  `AllergenMatcherTest` record this.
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
