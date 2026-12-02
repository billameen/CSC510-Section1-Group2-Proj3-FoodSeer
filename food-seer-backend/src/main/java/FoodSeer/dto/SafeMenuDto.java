package FoodSeer.dto;

import java.util.List;

/**
 * The menu one customer may be shown, from {@code GET /api/foods/safe}.
 *
 * Every dish on the active menu is either in {@code foods} or counted in
 * exactly one of the hidden counts, so
 * {@code foods.size() + hiddenForAllergens + hiddenOutOfStock + hiddenOverBudget == menuSize}.
 *
 * @param foods
 *            the dishes the customer may be shown, in menu order
 * @param menuSize
 *            how many dishes are on the active menu
 * @param hiddenForAllergens
 *            dishes with a tag that touches the customer's restrictions
 * @param hiddenOutOfStock
 *            safe dishes with none left
 * @param hiddenOverBudget
 *            safe, in-stock dishes that cost more than the budget tier allows
 * @param costPreference
 *            the budget tier that was applied ("budget", "moderate",
 *            "premium", "no-limit"), or null if none is saved
 * @param dietaryRestrictions
 *            the saved restrictions that were applied, or null if none
 */
public record SafeMenuDto(List<FoodDto> foods, int menuSize, int hiddenForAllergens, int hiddenOutOfStock,
        int hiddenOverBudget, String costPreference, String dietaryRestrictions) {
}
