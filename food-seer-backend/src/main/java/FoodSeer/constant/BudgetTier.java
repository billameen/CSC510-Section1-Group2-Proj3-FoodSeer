package FoodSeer.constant;

import java.util.Locale;

/**
 * The budget a customer picks on the Preferences page. It is stored on the
 * user as {@link #value()} ("budget", "moderate", "premium" or "no-limit").
 * Every value that comes in from a request goes through {@link #parse(String)},
 * so an invented tier is rejected with a 400 instead of being stored as-is.
 *
 * This is the only place the tiers' prices live: the safe menu, the chat
 * assistant's prompt and the weekly meal planner all read them from here.
 */
public enum BudgetTier {

    /** Dishes up to $10; meal plans up to $350 a week. */
    BUDGET("budget", 10, 350),

    /** Dishes up to $20; meal plans up to $500 a week. */
    MODERATE("moderate", 20, 500),

    /** Any dish on the menu; meal plans up to $700 a week. */
    PREMIUM("premium", null, 700),

    /** Any dish on the menu and no weekly cap. */
    NO_LIMIT("no-limit", null, null);

    private final String value;
    private final Integer maxDishPrice;
    private final Integer defaultWeeklyCap;

    BudgetTier(final String value, final Integer maxDishPrice, final Integer defaultWeeklyCap) {
        this.value = value;
        this.maxDishPrice = maxDishPrice;
        this.defaultWeeklyCap = defaultWeeklyCap;
    }

    /**
     * @return what is stored on the user and sent to the frontend, for example
     *         "no-limit"
     */
    public String value() {
        return value;
    }

    /**
     * @return the most one dish may cost, in dollars, or null for any price
     */
    public Integer maxDishPrice() {
        return maxDishPrice;
    }

    /**
     * @return the meal planner's starting weekly price cap, in dollars, or null
     *         for no cap
     */
    public Integer defaultWeeklyCap() {
        return defaultWeeklyCap;
    }

    /**
     * @param price
     *            a dish's price in dollars
     * @return true if a customer on this tier may be shown the dish
     */
    public boolean allows(final int price) {
        return maxDishPrice == null || price <= maxDishPrice;
    }

    /**
     * Parses a tier from a request. Case, spaces and underscores don't matter:
     * "Premium", "NO_LIMIT" and "no limit" are all accepted.
     *
     * @param text
     *            the tier from the request, may be null
     * @return the tier, or null if the text is null or blank (no preference
     *         saved, which means no limit)
     * @throws IllegalArgumentException
     *             if the text is not one of the four tiers
     */
    public static BudgetTier parse(final String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        final String key = text.trim().toLowerCase(Locale.ROOT).replaceAll("[\\s_]+", "-");
        for (final BudgetTier tier : values()) {
            if (tier.value.equals(key)) {
                return tier;
            }
        }
        throw new IllegalArgumentException(
                "Unknown budget: " + text.trim() + ". Choose budget, moderate, premium or no-limit.");
    }

    /**
     * Reads the tier stored on a user. Never throws: a value saved before tiers
     * were checked is treated as no preference, which means no limit.
     *
     * @param stored
     *            the user's saved cost preference, may be null
     * @return the tier, or null if nothing valid is saved
     */
    public static BudgetTier fromStored(final String stored) {
        try {
            return parse(stored);
        } catch (final IllegalArgumentException e) {
            return null;
        }
    }

    /**
     * @param stored
     *            the user's saved cost preference, may be null
     * @return the most one dish may cost for that user, or null for any price
     */
    public static Integer maxDishPriceFor(final String stored) {
        final BudgetTier tier = fromStored(stored);
        return tier == null ? null : tier.maxDishPrice;
    }
}
