package FoodSeer.constant;

// Set gives O(1) membership checking for isValid()
import java.util.Set;

// holds the fixed list of recognized meal-type strings
public final class MealType {

    // private constructor: this class is a namespace for constants, never instantiated
    private MealType() {
        // prevent instantiation
    }

    // the three recognized meal-slot values
    public static final String BREAKFAST = "BREAKFAST";
    public static final String LUNCH = "LUNCH";
    public static final String DINNER = "DINNER";

    // precomputed set of the valid values above, used by isValid()
    private static final Set<String> VALID = Set.of(BREAKFAST, LUNCH, DINNER);

    // returns true only for a non-null value matching one of the three constants, case-insensitively
    public static boolean isValid(final String value) {
        return value != null && VALID.contains(value.toUpperCase());
    }

    /**
     * Checks and tidies a list of meal types, as staff tag a dish: upper case,
     * no duplicates, in the order breakfast, lunch, dinner.
     *
     * @param values
     *            meal types in any case; null or empty means "any meal"
     * @return the tidy list, empty for "any meal"
     * @throws IllegalArgumentException
     *             if a value is not breakfast, lunch or dinner
     */
    public static java.util.List<String> normalizeAll(final java.util.Collection<String> values) {
        final java.util.List<String> result = new java.util.ArrayList<>();
        if (values == null) {
            return result;
        }
        for (final String value : values) {
            if (!isValid(value == null ? null : value.trim())) {
                throw new IllegalArgumentException("Unknown meal type: " + value
                        + ". Use BREAKFAST, LUNCH or DINNER.");
            }
        }
        for (final String meal : new String[] { BREAKFAST, LUNCH, DINNER }) {
            if (values.stream().anyMatch(v -> v.trim().equalsIgnoreCase(meal))) {
                result.add(meal);
            }
        }
        return result;
    }
}
