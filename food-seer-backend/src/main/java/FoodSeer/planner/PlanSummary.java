package FoodSeer.planner;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Writes the short plain-language description shown above a weekly plan. It
 * only restates numbers the planner already worked out, so it can never name
 * a dish that is not in the plan.
 */
public final class PlanSummary {

    private PlanSummary() {
    }

    /**
     * Describes a week in two or three sentences.
     *
     * @param report
     *            the week's report
     * @param mealCounts
     *            how often each dish name appears, in any order
     * @return the summary
     */
    public static String template(final PlanEvaluator.Report report, final Map<String, Integer> mealCounts) {
        final List<PlanEvaluator.DayReport> days = report.days();
        if (days.isEmpty()) {
            return "Nothing is planned for this week yet.";
        }
        final int target = days.get(0).target();
        int total = 0;
        int onTarget = 0;
        for (final PlanEvaluator.DayReport day : days) {
            total += day.calories();
            if (day.status() == PlanEvaluator.DayStatus.GREEN) {
                onTarget++;
            }
        }
        final StringBuilder text = new StringBuilder();
        text.append("This week averages ").append(Math.round(total / (double) days.size()))
                .append(" kcal a day against your ").append(target).append(" kcal target, with ")
                .append(onTarget == days.size() ? "every day" : onTarget + " of " + days.size() + " days")
                .append(" within 10%.");
        text.append(" It costs $").append(report.weeklyCost());
        if (report.weeklyPriceCap() != null) {
            text.append(report.weeklyCost() <= report.weeklyPriceCap() ? " of your $" : ", over your $")
                    .append(report.weeklyPriceCap()).append(" cap");
        }
        text.append('.');
        final List<String> favorites = mostPlanned(mealCounts);
        if (!favorites.isEmpty()) {
            text.append(" You'll see ").append(join(favorites)).append(" more than once.");
        }
        return text.toString();
    }

    /**
     * Counts dish names in a plan's meals.
     *
     * @param meals
     *            the meals
     * @return how often each dish appears, in first-seen order
     */
    public static Map<String, Integer> counts(final Iterable<List<Dish>> meals) {
        final Map<String, Integer> counts = new LinkedHashMap<>();
        for (final List<Dish> meal : meals) {
            for (final Dish dish : meal) {
                counts.merge(dish.name(), 1, Integer::sum);
            }
        }
        return counts;
    }

    private static List<String> mostPlanned(final Map<String, Integer> counts) {
        final List<Map.Entry<String, Integer>> repeated = new ArrayList<>();
        for (final Map.Entry<String, Integer> e : counts.entrySet()) {
            if (e.getValue() > 1) {
                repeated.add(e);
            }
        }
        repeated.sort(Map.Entry.<String, Integer> comparingByValue().reversed()
                .thenComparing(Map.Entry.comparingByKey(Comparator.naturalOrder())));
        final List<String> names = new ArrayList<>();
        for (int i = 0; i < Math.min(2, repeated.size()); i++) {
            names.add(titleCase(repeated.get(i).getKey()));
        }
        return names;
    }

    private static String join(final List<String> names) {
        return names.size() == 1 ? names.get(0) : names.get(0) + " and " + names.get(1);
    }

    /**
     * @param name
     *            a dish name such as "CHICKEN WRAP"
     * @return "Chicken Wrap"
     */
    public static String titleCase(final String name) {
        final StringBuilder out = new StringBuilder();
        boolean start = true;
        for (final char c : name.toCharArray()) {
            out.append(start ? Character.toUpperCase(c) : Character.toLowerCase(c));
            start = !Character.isLetterOrDigit(c);
        }
        return out.toString();
    }
}
