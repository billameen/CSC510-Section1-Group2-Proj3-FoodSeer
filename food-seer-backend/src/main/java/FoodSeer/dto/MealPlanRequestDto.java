package FoodSeer.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * Asks for a weekly plan. Every field is optional: a missing field keeps the
 * week's current setting, or the default for a new plan.
 *
 * @param weekStart
 *            any day of the week to plan; this week if null
 * @param dailyCalorieTarget
 *            calories per day, 800 to 5000; default is the saved goal plus
 *            today's burned calories, or 2000
 * @param weeklyPriceCap
 *            most the week may cost in dollars; 0 removes the cap; default
 *            comes from the saved cost preference
 * @param maxRepeats
 *            1 or 2: the most times one dish may appear in the week
 * @param avoidFoodIds
 *            dishes never to plan
 * @param preferFoodIds
 *            dishes to favor
 * @param skipMeals
 *            meal types to leave out every day, for example ["BREAKFAST"]
 */
public record MealPlanRequestDto(LocalDate weekStart, Integer dailyCalorieTarget, Integer weeklyPriceCap,
        Integer maxRepeats, List<Long> avoidFoodIds, List<Long> preferFoodIds, List<String> skipMeals) {

    /**
     * @return a request that changes nothing: plan this week with the defaults
     */
    public static MealPlanRequestDto thisWeek() {
        return new MealPlanRequestDto(null, null, null, null, null, null, null);
    }
}
