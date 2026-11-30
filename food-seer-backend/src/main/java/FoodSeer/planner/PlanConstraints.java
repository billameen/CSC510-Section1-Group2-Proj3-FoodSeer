package FoodSeer.planner;

import java.util.Set;

/**
 * The rules one weekly plan must follow, beyond safety and stock which always
 * apply.
 *
 * @param dailyCalorieTarget
 *            calories per day; each day should land within 10% of it
 * @param weeklyPriceCap
 *            the most the week may cost in dollars, or null for no cap
 * @param maxRepeats
 *            the most times one dish may appear in the week, 1 or 2
 * @param avoidFoodIds
 *            dishes never to plan
 * @param preferFoodIds
 *            dishes to favor
 * @param skipMeals
 *            meal types to leave out every day, for example BREAKFAST
 */
public record PlanConstraints(int dailyCalorieTarget, Integer weeklyPriceCap, int maxRepeats, Set<Long> avoidFoodIds,
        Set<Long> preferFoodIds, Set<String> skipMeals) {

    /** The most times a dish may appear in a week. */
    public static final int MAX_REPEATS = 2;

    /** Lowest daily target the planner accepts. */
    public static final int MIN_DAILY_TARGET = 800;

    /** Highest daily target the planner accepts. */
    public static final int MAX_DAILY_TARGET = 5000;

    /**
     * Checks and normalizes the values.
     */
    public PlanConstraints {
        if (dailyCalorieTarget < MIN_DAILY_TARGET || dailyCalorieTarget > MAX_DAILY_TARGET) {
            throw new IllegalArgumentException("The daily calorie target must be between " + MIN_DAILY_TARGET
                    + " and " + MAX_DAILY_TARGET + ".");
        }
        if (weeklyPriceCap != null && weeklyPriceCap <= 0) {
            throw new IllegalArgumentException("The weekly price cap must be positive.");
        }
        if (maxRepeats < 1 || maxRepeats > MAX_REPEATS) {
            throw new IllegalArgumentException("A dish may repeat 1 or 2 times a week.");
        }
        avoidFoodIds = avoidFoodIds == null ? Set.of() : Set.copyOf(avoidFoodIds);
        preferFoodIds = preferFoodIds == null ? Set.of() : Set.copyOf(preferFoodIds);
        skipMeals = skipMeals == null ? Set.of() : Set.copyOf(skipMeals);
        if (skipMeals.containsAll(MealSlot.MEALS_IN_ORDER)) {
            throw new IllegalArgumentException("A plan needs at least one meal a day.");
        }
    }

    /**
     * The usual rules for a target and cap: at most twice a week, nothing
     * avoided, preferred or skipped.
     *
     * @param dailyCalorieTarget
     *            calories per day
     * @param weeklyPriceCap
     *            dollars per week, or null
     * @return the constraints
     */
    public static PlanConstraints of(final int dailyCalorieTarget, final Integer weeklyPriceCap) {
        return new PlanConstraints(dailyCalorieTarget, weeklyPriceCap, MAX_REPEATS, Set.of(), Set.of(), Set.of());
    }
}
