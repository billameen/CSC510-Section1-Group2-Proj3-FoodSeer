package FoodSeer.planner;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import FoodSeer.constant.MealType;

/**
 * One meal in a week: a date and BREAKFAST, LUNCH or DINNER.
 *
 * @param date
 *            the day
 * @param mealType
 *            one of {@link MealType}'s constants
 */
public record MealSlot(LocalDate date, String mealType) {

    /** The meals of a day, in the order they are eaten. */
    public static final List<String> MEALS_IN_ORDER = List.of(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER);

    /** Days in a plan. */
    public static final int DAYS = 7;

    /**
     * Creates a slot, checking the meal type.
     *
     * @param date
     *            the day, not null
     * @param mealType
     *            BREAKFAST, LUNCH or DINNER, any case
     */
    public MealSlot {
        if (date == null) {
            throw new IllegalArgumentException("A meal needs a date.");
        }
        if (!MealType.isValid(mealType)) {
            throw new IllegalArgumentException("Unknown meal type: " + mealType);
        }
        mealType = mealType.toUpperCase();
    }

    /**
     * Lists the 21 meals of a week in time order.
     *
     * @param weekStart
     *            the first day
     * @return 7 days x breakfast, lunch, dinner
     */
    public static List<MealSlot> week(final LocalDate weekStart) {
        final List<MealSlot> slots = new ArrayList<>();
        for (int day = 0; day < DAYS; day++) {
            for (final String meal : MEALS_IN_ORDER) {
                slots.add(new MealSlot(weekStart.plusDays(day), meal));
            }
        }
        return slots;
    }
}
