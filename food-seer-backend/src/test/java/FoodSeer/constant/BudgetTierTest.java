package FoodSeer.constant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class BudgetTierTest {

    @ParameterizedTest
    @CsvSource({ "budget, BUDGET", "Moderate, MODERATE", "  PREMIUM  , PREMIUM", "no-limit, NO_LIMIT",
        "NO_LIMIT, NO_LIMIT", "no limit, NO_LIMIT" })
    void parsesEachTierInAnySpelling(final String text, final BudgetTier expected) {
        assertEquals(expected, BudgetTier.parse(text));
    }

    @Test
    void nullOrBlankMeansNoPreference() {
        assertNull(BudgetTier.parse(null));
        assertNull(BudgetTier.parse(""));
        assertNull(BudgetTier.parse("   "));
    }

    @ParameterizedTest
    @ValueSource(strings = { "LOW", "one-million-dollars", "cheap", "35", "premium plus" })
    void rejectsAnythingElse(final String text) {
        final IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> BudgetTier.parse(text));
        assertTrue(e.getMessage().startsWith("Unknown budget: " + text.trim() + "."), e.getMessage());
    }

    @Test
    void storedValuesAreTheFrontendsValues() {
        assertEquals("budget", BudgetTier.BUDGET.value());
        assertEquals("moderate", BudgetTier.MODERATE.value());
        assertEquals("premium", BudgetTier.PREMIUM.value());
        assertEquals("no-limit", BudgetTier.NO_LIMIT.value());
    }

    @Test
    void premiumHasNoPerDishCap() {
        assertNull(BudgetTier.PREMIUM.maxDishPrice());
        assertTrue(BudgetTier.PREMIUM.allows(35));
        assertTrue(BudgetTier.PREMIUM.allows(1000));
    }

    @Test
    void cheaperTiersCapEachDish() {
        assertTrue(BudgetTier.BUDGET.allows(10));
        assertFalse(BudgetTier.BUDGET.allows(11));
        assertTrue(BudgetTier.MODERATE.allows(20));
        assertFalse(BudgetTier.MODERATE.allows(21));
        assertTrue(BudgetTier.NO_LIMIT.allows(1000));
    }

    @Test
    void weeklyCapsAreTheMealPlannersDefaults() {
        assertEquals(350, BudgetTier.BUDGET.defaultWeeklyCap());
        assertEquals(500, BudgetTier.MODERATE.defaultWeeklyCap());
        assertEquals(700, BudgetTier.PREMIUM.defaultWeeklyCap());
        assertNull(BudgetTier.NO_LIMIT.defaultWeeklyCap());
    }

    @Test
    void aStoredValueThatIsNotATierIsNoPreference() {
        assertNull(BudgetTier.fromStored("LOW"));
        assertNull(BudgetTier.maxDishPriceFor("LOW"));
        assertNull(BudgetTier.maxDishPriceFor(null));
        assertEquals(BudgetTier.MODERATE, BudgetTier.fromStored("MODERATE"));
        assertEquals(10, BudgetTier.maxDishPriceFor("budget"));
    }
}
