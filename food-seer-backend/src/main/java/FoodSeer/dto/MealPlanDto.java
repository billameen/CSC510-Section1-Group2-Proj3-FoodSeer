package FoodSeer.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * A weekly meal plan as the planner page shows it.
 *
 * @param id
 *            the plan id
 * @param weekStart
 *            the Monday the plan starts on
 * @param dailyCalorieTarget
 *            calories per day the plan aims for
 * @param weeklyPriceCap
 *            dollars per week, or null for no cap
 * @param maxRepeats
 *            most times one dish may appear
 * @param avoidFoodIds
 *            dishes never planned
 * @param preferFoodIds
 *            dishes favored
 * @param skipMeals
 *            meal types left out every day
 * @param summary
 *            a short description of the week
 * @param weeklyCost
 *            what the planned dishes cost together
 * @param warnings
 *            problems with the plan as a whole
 * @param days
 *            the seven days, in order
 */
public record MealPlanDto(Long id, LocalDate weekStart, int dailyCalorieTarget, Integer weeklyPriceCap,
        int maxRepeats, List<Long> avoidFoodIds, List<Long> preferFoodIds, List<String> skipMeals, String summary,
        int weeklyCost, List<String> warnings, List<Day> days) {

    /**
     * One day of the plan.
     *
     * @param date
     *            the day
     * @param calories
     *            planned calories
     * @param target
     *            the daily target
     * @param status
     *            GREEN within 10% of the target, AMBER within 20%, RED otherwise
     * @param warnings
     *            what is wrong with this day
     * @param meals
     *            breakfast, lunch and dinner, in that order
     */
    public record Day(LocalDate date, int calories, int target, String status, List<String> warnings,
            List<Meal> meals) {
    }

    /**
     * One meal.
     *
     * @param mealType
     *            BREAKFAST, LUNCH or DINNER
     * @param skipped
     *            true if the customer leaves this meal out
     * @param locked
     *            true if pinned; regenerating keeps it
     * @param eaten
     *            true once marked as eaten
     * @param orderId
     *            the order placed for it, or null
     * @param calories
     *            total calories
     * @param price
     *            total price in dollars
     * @param dishes
     *            1 to 3 dishes, or none
     */
    public record Meal(String mealType, boolean skipped, boolean locked, boolean eaten, Long orderId, int calories,
            int price, List<Dish> dishes) {
    }

    /**
     * One dish.
     *
     * @param foodId
     *            the menu food id
     * @param foodName
     *            its name
     * @param calories
     *            calories when planned
     * @param price
     *            price when planned
     * @param allergens
     *            its allergen tags on the menu now
     */
    public record Dish(Long foodId, String foodName, int calories, int price, List<String> allergens) {
    }
}
