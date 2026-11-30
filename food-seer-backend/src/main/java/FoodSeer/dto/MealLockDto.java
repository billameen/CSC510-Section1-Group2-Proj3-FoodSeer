package FoodSeer.dto;

/**
 * Pins or unpins a meal.
 *
 * @param locked
 *            true to keep the meal when the week is regenerated
 */
public record MealLockDto(boolean locked) {
}
