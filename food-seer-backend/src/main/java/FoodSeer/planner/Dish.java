package FoodSeer.planner;

import java.util.List;
import java.util.Set;

import FoodSeer.entity.Food;

/**
 * What the planner needs to know about a menu dish.
 *
 * @param id
 *            the food id
 * @param name
 *            the food name
 * @param calories
 *            calories in one serving
 * @param price
 *            price in dollars
 * @param rating
 *            average customer rating, 0 to 5
 * @param mealTypes
 *            the meals it may be planned for; empty means any meal
 * @param allergens
 *            its allergen tags
 */
public record Dish(long id, String name, int calories, int price, double rating, Set<String> mealTypes,
        List<String> allergens) {

    /**
     * Copies what the planner needs from a menu food.
     *
     * @param food
     *            an active food with known calories
     * @return the dish
     */
    public static Dish of(final Food food) {
        return new Dish(food.getId(), food.getFoodName(), food.getCalories(), food.getPrice(),
                food.getRating() == null ? 0.0 : food.getRating(),
                food.getMealTypes() == null ? Set.of() : Set.copyOf(food.getMealTypes()),
                food.getAllergies() == null ? List.of() : List.copyOf(food.getAllergies()));
    }

    /**
     * @param mealType
     *            BREAKFAST, LUNCH or DINNER
     * @return true if this dish may be planned for that meal
     */
    public boolean fits(final String mealType) {
        return mealTypes == null || mealTypes.isEmpty() || mealTypes.contains(mealType);
    }
}
