package FoodSeer.service;

import java.util.Collection;

import FoodSeer.entity.Food;

/**
 * The one rule for whether a dish may be offered to a customer.
 *
 * Every place that decides which dishes a customer sees calls this class:
 * the assistant ({@link FoodSeer.chat.ChatSafetyFilter} and
 * {@link FoodSeer.service.impl.ChatServiceImpl}) and the weekly meal planner
 * ({@link FoodSeer.planner.WeeklyPlanner} and
 * {@link FoodSeer.service.impl.MealPlanServiceImpl}). Keeping one copy means
 * two pages can never give the same customer different answers about the same
 * dish.
 *
 * Allergen matching itself is done by {@link AllergenMatcher}, the matcher
 * allergy trace-back uses, so "PEANUTS", "peanut allergy" and "nuts" all hide
 * a dish tagged PEANUTS.
 */
public final class MenuSafety {

    private MenuSafety() {
        // utility class
    }

    /**
     * @param food
     *            a dish, may be null
     * @return true if it is active and at least one is in stock
     */
    public static boolean isInStock(final Food food) {
        return food != null && food.isActive() && food.getAmount() > 0;
    }

    /**
     * Checks a dish's allergen tags against a customer's restrictions.
     *
     * @param food
     *            a dish
     * @param restrictions
     *            the customer's saved restrictions, such as "PEANUTS, no dairy
     *            products"; may be null
     * @return true if no tag on the dish touches any restriction
     */
    public static boolean isSafeFor(final Food food, final String restrictions) {
        return tagsSafeFor(food.getAllergies(), restrictions);
    }

    /**
     * Checks a list of allergen tags against a customer's restrictions. This is
     * the same check as {@link #isSafeFor(Food, String)}, for things that are
     * not dishes on the menu, such as pantry pairing recipes.
     *
     * @param tags
     *            allergen tags such as ["MILK", "TREE-NUTS"]; may be null
     * @param restrictions
     *            the customer's saved restrictions; may be null
     * @return true if no tag touches any restriction
     */
    public static boolean tagsSafeFor(final Collection<String> tags, final String restrictions) {
        if (restrictions == null || restrictions.isBlank() || tags == null) {
            return true;
        }
        for (final String tag : tags) {
            if (tag != null && !tag.isBlank() && AllergenMatcher.restrictionsAffectedBy(restrictions, tag)) {
                return false;
            }
        }
        return true;
    }
}
