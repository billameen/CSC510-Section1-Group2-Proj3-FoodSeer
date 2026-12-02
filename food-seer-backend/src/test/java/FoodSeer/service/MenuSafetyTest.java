package FoodSeer.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import FoodSeer.constant.BudgetTier;
import FoodSeer.entity.Food;
import FoodSeer.service.MenuSafety.HiddenReason;

/**
 * The one rule for whether a dish may be offered. Its callers (the assistant's
 * filter, the meal planner) have their own tests for what they do with the
 * answer.
 */
class MenuSafetyTest {

    static Food food(final String name, final int stock, final String... tags) {
        return new Food(name, stock, 10, new ArrayList<>(Arrays.asList(tags)));
    }

    private static final Food COOKIES = food("COOKIES", 5, "GLUTEN", "WHEAT", "MILK", "DAIRY", "EGGS", "SOY",
            "TREE-NUTS", "PEANUTS");
    private static final Food LOBSTER = food("LOBSTER", 5, "SHELLFISH");
    private static final Food SALAD = food("GARDEN SALAD", 5);

    @Test
    void inStockMeansActiveWithAtLeastOneLeft() {
        assertTrue(MenuSafety.isInStock(SALAD));
        assertFalse(MenuSafety.isInStock(food("SALMON", 0, "FISH")));
        assertFalse(MenuSafety.isInStock(null));
    }

    @Test
    void aRemovedDishIsNotInStock() {
        final Food removed = food("OLD SPECIAL", 5);
        removed.setActive(false);

        assertFalse(MenuSafety.isInStock(removed));
    }

    /** The phrasings people type, matched the same way allergy trace-back matches them. */
    @ParameterizedTest
    @CsvSource({ "PEANUTS", "peanut allergy", "allergic to peanuts", "nuts", "tree nuts", "no dairy products",
        "lactose intolerant", "egg whites", "gluten", "Milk" })
    void freeTextRestrictionsMakeTheDishUnsafe(final String restriction) {
        assertFalse(MenuSafety.isSafeFor(COOKIES, restriction), restriction);
    }

    @Test
    void fishDoesNotBlockShellfishAndShellfishDoesNotBlockFish() {
        assertTrue(MenuSafety.isSafeFor(LOBSTER, "fish"));
        assertTrue(MenuSafety.isSafeFor(food("TUNA", 5, "FISH"), "shellfish"));
    }

    @Test
    void anyOneOfSeveralRestrictionsIsEnough() {
        assertFalse(MenuSafety.isSafeFor(LOBSTER, "PEANUTS, SHELLFISH"));
        assertTrue(MenuSafety.isSafeFor(LOBSTER, "PEANUTS, MILK"));
    }

    @Test
    void noRestrictionsMeansEveryDishIsSafe() {
        assertTrue(MenuSafety.isSafeFor(COOKIES, null));
        assertTrue(MenuSafety.isSafeFor(COOKIES, ""));
        assertTrue(MenuSafety.isSafeFor(COOKIES, "  "));
    }

    @Test
    void aDishWithNoTagsIsSafe() {
        final Food untagged = food("MYSTERY", 5);
        untagged.setAllergies(null);

        assertTrue(MenuSafety.isSafeFor(untagged, "PEANUTS"));
        assertTrue(MenuSafety.isSafeFor(SALAD, "PEANUTS"));
    }

    @Test
    void blankTagsAreIgnored() {
        assertTrue(MenuSafety.isSafeFor(food("TOAST", 5, "", "  "), "PEANUTS"));
    }

    @Test
    void tagsSafeForIsTheSameCheckWithoutADish() {
        assertFalse(MenuSafety.tagsSafeFor(List.of("MILK", "DAIRY"), "lactose intolerant"));
        assertTrue(MenuSafety.tagsSafeFor(List.of("EGGS", "MUSTARD"), "MILK"));
        assertTrue(MenuSafety.tagsSafeFor(null, "MILK"));
        assertTrue(MenuSafety.tagsSafeFor(List.of(), "MILK"));
    }

    // whyHidden: the safe menu's reasons, one per dish

    @Test
    void aSafeInStockDishWithinBudgetIsShown() {
        assertNull(MenuSafety.whyHidden(SALAD, "PEANUTS", BudgetTier.BUDGET));
        assertNull(MenuSafety.whyHidden(SALAD, null, null));
    }

    @Test
    void eachReasonIsReported() {
        final Food pricey = new Food("RIBEYE", 5, 30, new ArrayList<>(List.of("MEAT", "BEEF")));

        assertEquals(HiddenReason.ALLERGEN, MenuSafety.whyHidden(COOKIES, "peanuts", null));
        assertEquals(HiddenReason.OUT_OF_STOCK, MenuSafety.whyHidden(food("SALMON", 0, "FISH"), "PEANUTS", null));
        assertEquals(HiddenReason.OVER_BUDGET, MenuSafety.whyHidden(pricey, "PEANUTS", BudgetTier.MODERATE));
    }

    @Test
    void anAllergenIsReportedBeforeStockAndBudget() {
        final Food soldOutPricey = new Food("LOBSTER", 0, 35, new ArrayList<>(List.of("SHELLFISH")));

        assertEquals(HiddenReason.ALLERGEN, MenuSafety.whyHidden(soldOutPricey, "shellfish", BudgetTier.BUDGET));
        assertEquals(HiddenReason.OUT_OF_STOCK, MenuSafety.whyHidden(soldOutPricey, null, BudgetTier.BUDGET));
    }

    @Test
    void premiumAndNoLimitShowEveryPrice() {
        final Food lobster = new Food("LOBSTER", 5, 35, new ArrayList<>(List.of("SHELLFISH")));

        assertNull(MenuSafety.whyHidden(lobster, null, BudgetTier.PREMIUM));
        assertNull(MenuSafety.whyHidden(lobster, null, BudgetTier.NO_LIMIT));
    }
}
