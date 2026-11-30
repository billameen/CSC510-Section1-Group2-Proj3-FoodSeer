package FoodSeer.planner;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Checks a week of meals against its targets: each day's calories against the
 * daily target, the week's cost against the cap, and empty meals.
 *
 * It works on calories and prices only, so it can check a plan fresh from
 * {@link WeeklyPlanner} or one read back from the database after swaps.
 */
public final class PlanEvaluator {

    /** Days within this share of the target are on target. */
    public static final double ON_TARGET = WeeklyPlanner.WINDOW;

    /** Days within this share of the target are close; further is off. */
    public static final double CLOSE = 0.20;

    /** A week costing at least this share of its cap is treated as held back by the cap. */
    static final double CAP_BINDS = 0.95;

    /** How a day's calories compare with the target. */
    public enum DayStatus {
        /** Within 10%. */
        GREEN,
        /** Within 20%. */
        AMBER,
        /** Further off, or nothing planned. */
        RED
    }

    /**
     * One planned meal as the evaluator sees it.
     *
     * @param slot
     *            which meal
     * @param calories
     *            total calories of its dishes
     * @param price
     *            total price of its dishes
     * @param dishCount
     *            how many dishes it holds; 0 means empty
     * @param skipped
     *            true if the customer chose to skip this meal type
     */
    public record Meal(MealSlot slot, int calories, int price, int dishCount, boolean skipped) {
    }

    /**
     * One day's result.
     *
     * @param date
     *            the day
     * @param calories
     *            planned calories
     * @param target
     *            the daily target
     * @param status
     *            green, amber or red
     * @param warnings
     *            what is wrong with this day, for the customer
     */
    public record DayReport(LocalDate date, int calories, int target, DayStatus status, List<String> warnings) {
    }

    /**
     * The whole week's result.
     *
     * @param days
     *            one report per day, in order
     * @param weeklyCost
     *            the planned cost
     * @param weeklyPriceCap
     *            the cap, or null
     * @param warnings
     *            problems with the plan as a whole
     */
    public record Report(List<DayReport> days, int weeklyCost, Integer weeklyPriceCap, List<String> warnings) {

        /**
         * @return true if any day or the week has a warning
         */
        public boolean hasWarnings() {
            return !warnings.isEmpty() || days.stream().anyMatch(d -> !d.warnings().isEmpty());
        }
    }

    private PlanEvaluator() {
        // utility class
    }

    /**
     * Checks a week.
     *
     * @param meals
     *            the planned meals, in any order
     * @param dailyTarget
     *            calories per day
     * @param weeklyPriceCap
     *            dollars per week, or null
     * @param safeDishCount
     *            how many dishes were safe and available to plan from, or -1
     *            if unknown
     * @return the report
     */
    public static Report evaluate(final List<Meal> meals, final int dailyTarget, final Integer weeklyPriceCap,
            final int safeDishCount) {
        final Map<LocalDate, List<Meal>> byDay = new LinkedHashMap<>();
        int cost = 0;
        for (final Meal meal : meals) {
            byDay.computeIfAbsent(meal.slot().date(), d -> new ArrayList<>()).add(meal);
            cost += meal.price();
        }

        final List<DayReport> days = new ArrayList<>();
        int offDays = 0;
        for (final Map.Entry<LocalDate, List<Meal>> day : byDay.entrySet().stream()
                .sorted(Map.Entry.comparingByKey()).toList()) {
            int calories = 0;
            final List<String> warnings = new ArrayList<>();
            for (final Meal meal : day.getValue()) {
                calories += meal.calories();
                if (!meal.skipped() && meal.dishCount() == 0) {
                    warnings.add("No safe dish fits " + meal.slot().mealType().toLowerCase() + ".");
                }
            }
            final DayStatus status = status(calories, dailyTarget);
            if (status != DayStatus.GREEN) {
                offDays++;
                warnings.add(calories < dailyTarget
                        ? calories + " kcal is below your " + dailyTarget + " kcal target."
                        : calories + " kcal is above your " + dailyTarget + " kcal target.");
            }
            days.add(new DayReport(day.getKey(), calories, dailyTarget, status, List.copyOf(warnings)));
        }

        final List<String> warnings = new ArrayList<>();
        if (weeklyPriceCap != null && cost > weeklyPriceCap) {
            warnings.add("This week costs $" + cost + ", over your $" + weeklyPriceCap + " cap.");
        }
        if (offDays > 0 && weeklyPriceCap != null && cost >= weeklyPriceCap * CAP_BINDS) {
            // The money ran out before the calories did.
            warnings.add(offDays + (offDays == 1 ? " day misses" : " days miss") + " the calorie target within your $"
                    + weeklyPriceCap + " cap. A higher cap would help.");
        } else if (offDays > 0 && safeDishCount >= 0) {
            warnings.add("Only " + safeDishCount + (safeDishCount == 1 ? " dish is" : " dishes are")
                    + " safe for your allergies and in stock, so " + offDays + (offDays == 1 ? " day misses" : " days miss")
                    + " the calorie target.");
        }
        return new Report(List.copyOf(days), cost, weeklyPriceCap, List.copyOf(warnings));
    }

    /**
     * @param calories
     *            a day's calories
     * @param target
     *            the daily target
     * @return green within 10%, amber within 20%, red otherwise
     */
    public static DayStatus status(final int calories, final int target) {
        final double off = Math.abs(calories - target) / (double) target;
        if (off <= ON_TARGET + 1e-9) {
            return DayStatus.GREEN;
        }
        return off <= CLOSE + 1e-9 ? DayStatus.AMBER : DayStatus.RED;
    }
}
