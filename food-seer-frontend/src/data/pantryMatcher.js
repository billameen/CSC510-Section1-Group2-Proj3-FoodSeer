
import { pantryRecipes } from './pantryRecipes';

// Recommend recipes for a restaurant entree, ranked by pantry availability.
// unsafeRecipeIds comes from the server (checkRecipeSafety in api.js), which
// checks each recipe's allergen tags against the customer's saved allergies
// with the same rule as the menu; this file does no allergy matching itself.
export const getPantryPairings = (entree, availableIngredients = [], unsafeRecipeIds = []) => {
  const owned = new Set(availableIngredients.map(item => item.trim().toLowerCase()));
  const unsafe = new Set(unsafeRecipeIds);

  return pantryRecipes
    .filter(recipe => recipe.entree.toUpperCase() === entree.trim().toUpperCase())
    .filter(recipe => !unsafe.has(recipe.id))
    .map(recipe => {
      const available = recipe.ingredients.filter(ingredient =>
        owned.has(ingredient.toLowerCase())
      );

      const missing = recipe.ingredients.filter(ingredient =>
        !owned.has(ingredient.toLowerCase())
      );

      return {
        ...recipe,
        available,
        missing,
        matchPercentage: Math.round(
          (available.length / recipe.ingredients.length) * 100
        ),
        readyToMake: missing.length === 0
      };
    })
    .sort((a, b) =>
      b.matchPercentage - a.matchPercentage ||
      a.minutes - b.minutes
    );
};
