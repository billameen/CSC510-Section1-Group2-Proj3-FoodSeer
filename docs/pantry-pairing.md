
# Pantry-Paired Ordering

## Why

Customers ordering restaurant food may also have ingredients at home that they want to use. However, deciding what to make with those ingredients can be difficult, especially when customers are unsure which recipes they can prepare with what they already have and which ingredients they would still need.

FoodSeer connects restaurant entrees with recipes based on ingredients selected from clickable pantry options. Pantry-Paired Ordering helps customers discover relevant recipes, compare ingredient matches, identify missing ingredients, and review preparation instructions before deciding whether to select or skip a suggestion.

## How it works

1. **Select pantry ingredients.** Customers choose ingredients from the available clickable pantry options rather than typing them manually.
2. **Choose an entree.** A customer selects a restaurant entree supported by Pantry-Paired Ordering.
3. **Find recipes.** FoodSeer retrieves recipes associated with the selected entree. The feature includes 16 recipes, with two recipes for each of eight supported entrees.
4. **Match pantry ingredients.** FoodSeer compares the selected pantry ingredients with each recipe's required ingredients and calculates an ingredient-match percentage.
5. **Rank suggestions.** Recipe suggestions are ranked according to their ingredient matches, helping customers identify recipes that make use of what they already have.
6. **Identify missing ingredients.** Each suggestion displays ingredients the customer would still need to prepare the recipe.
7. **Review preparation details.** Customers can review preparation time and cooking instructions before making a decision.
8. **Select or skip.** Customers can select a suggested recipe or skip it and continue with the ordering experience.

## Allergies

Recipes that touch the customer's saved allergies or diet are never suggested. The browser does not decide this: the first time the cart holds an entree with pairings, the page sends every recipe's allergen tags to `POST /api/foods/safe/check` in one call, and the server answers with the ids of the recipes this customer must not see. The server uses `MenuSafety`, the same rule as the menu, the safe menu and the AI assistant, so plurals, groups and diets count ("lactose intolerant" hides a MILK recipe, "gluten" hides a WHEAT one, "vegan" hides EGGS and MILK recipes).

Until the server answers, and if the check fails, no recipe is shown, so a recipe is never suggested unchecked.

Example request and response:

```json
{ "1": ["EGGS", "MUSTARD"], "2": ["MILK", "DAIRY", "LACTOSE"], "3": [] }
```

```json
{ "unsafe": ["2"] }
```

The endpoint is for customers only, checks at most 100 items per call, and uses only the caller's own saved restrictions. Recipes stay in the frontend (`pantryRecipes.js`); only their tags are sent.

## Try it

1. Start FoodSeer and log in as a customer.
2. Navigate to the order-creation page.
3. Select pantry ingredients using the available clickable options.
4. Select a restaurant entree supported by Pantry-Paired Ordering.
5. Review the suggested recipes and compare their ingredient-match percentages.
6. Review each recipe's missing ingredients, preparation time, and cooking instructions.
7. Select a recipe or skip the suggestion, then continue through the ordering experience.

## Code map

| Piece | File |
| :- | :- |
| Pantry-pairing interface and recipe selection | `food-seer-frontend/src/components/PantryPairing.js` |
| Ingredient matching, match percentages, missing ingredients, and recipe ranking; leaves out the ids the server marked unsafe | `food-seer-frontend/src/data/pantryMatcher.js` |
| Asks the server which recipes are unsafe (`checkRecipeSafety`) | `food-seer-frontend/src/services/api.js` |
| The allergy check for recipe tags | `food-seer-backend/src/main/java/FoodSeer/service/impl/SafeMenuServiceImpl.java` (`checkTags`), `FoodController.java` (`POST /api/foods/safe/check`) |
| Pantry-pairing recipe definitions | `food-seer-frontend/src/data/pantryRecipes.js` |
| Unit tests for recipe matching and filtering | `food-seer-frontend/src/data/pantryMatcher.test.js`, `food-seer-frontend/src/components/PantryPairing.test.js` |
| Integration with the order-creation page | `food-seer-frontend/src/pages/CreateOrder.js` |

## Tests

The pantry-matching test suite covers:

- The number of available recipes.
- Recipe ranking based on pantry ingredient matches.
- Identification of missing ingredients.
- Leaving out the recipes the server marked unsafe, and doing no allergy matching of its own.
- `PantryPairing.test.js`: every recipe is sent to the server once, unsafe ones are hidden, and nothing is shown while the check is pending or after it fails.
- Backend: `SafeMenuServiceImplTest` (`checkTags*`) and `FoodControllerTest` (`testSafetyCheck_*`) check the matching, the 400 for an empty request, and the 401.
- Handling of unsupported restaurant entrees.

The frontend tests run with `npm test` in `food-seer-frontend`.

