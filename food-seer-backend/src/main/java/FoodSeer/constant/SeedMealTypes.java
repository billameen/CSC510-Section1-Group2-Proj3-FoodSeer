package FoodSeer.constant;

import java.util.List;
import java.util.Map;

/**
 * The meals each dish of the sample menu may be planned for (Milestone 7).
 *
 * DataInitializer tags a fresh database with these, and
 * V5__food_meal_types.sql applies the same tags to databases seeded before
 * the tags existed, so keep the two in step. Dishes not listed (COOKIES,
 * FRUIT SALAD) may go in any meal.
 */
public final class SeedMealTypes {

    /** Dish name to the meals it may be planned for. */
    public static final Map<String, List<String>> TAGS = Map.ofEntries(

            Map.entry("COFFEE", List.of("BREAKFAST", "LUNCH")),
            Map.entry("TEA", List.of("BREAKFAST", "LUNCH", "DINNER")),
            Map.entry("BAGEL", List.of("BREAKFAST")),
            Map.entry("BANANA", List.of("BREAKFAST", "LUNCH")),
            Map.entry("APPLE", List.of("BREAKFAST", "LUNCH")),
            Map.entry("ORANGE JUICE", List.of("BREAKFAST")),
            Map.entry("YOGURT", List.of("BREAKFAST")),
            Map.entry("GRANOLA BAR", List.of("BREAKFAST")),
            Map.entry("TURKEY SANDWICH", List.of("LUNCH")),
            Map.entry("GARDEN SALAD", List.of("LUNCH", "DINNER")),
            Map.entry("CAESAR SALAD", List.of("LUNCH", "DINNER")),
            Map.entry("PASTA", List.of("LUNCH", "DINNER")),
            Map.entry("PIZZA SLICE", List.of("LUNCH", "DINNER")),
            Map.entry("BURRITO", List.of("LUNCH", "DINNER")),
            Map.entry("VEGETABLE SOUP", List.of("LUNCH", "DINNER")),
            Map.entry("CHICKEN NOODLE SOUP", List.of("LUNCH", "DINNER")),
            Map.entry("SUSHI ROLL", List.of("LUNCH", "DINNER")),
            Map.entry("CHICKEN WRAP", List.of("LUNCH")),
            Map.entry("STEAK", List.of("DINNER")),
            Map.entry("SALMON", List.of("DINNER")),
            Map.entry("LOBSTER", List.of("DINNER")),
            Map.entry("SUSHI PLATTER", List.of("DINNER")),
            Map.entry("RIBEYE", List.of("DINNER")),
            Map.entry("VEGGIE BURGER", List.of("LUNCH", "DINNER")),
            Map.entry("TOFU BOWL", List.of("LUNCH", "DINNER")),
            Map.entry("QUINOA SALAD", List.of("LUNCH", "DINNER")),
            Map.entry("HUMMUS WRAP", List.of("LUNCH")),
            Map.entry("CHOCOLATE CAKE", List.of("LUNCH", "DINNER")),
            Map.entry("ICE CREAM", List.of("LUNCH", "DINNER")));

    private SeedMealTypes() {
    }

    /**
     * @param foodName
     *            a sample dish name
     * @return its meals, or an empty list (any meal) if it is not listed
     */
    public static List<String> forDish(final String foodName) {
        return TAGS.getOrDefault(foodName, List.of());
    }
}
