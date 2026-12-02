package FoodSeer.dto;

/**
 * A change to a weekly plan in the customer's own words.
 *
 * @param message
 *            for example "cheaper, and no fish please"; at most 500
 *            characters
 */
public record MealPlanTweakRequestDto(String message) {
}
