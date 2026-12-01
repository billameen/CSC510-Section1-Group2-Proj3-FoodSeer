package FoodSeer.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import FoodSeer.dto.FoodDto;
import FoodSeer.dto.SafeMenuDto;
import FoodSeer.entity.Food;
import FoodSeer.entity.User;
import FoodSeer.planner.SeedMenu;
import FoodSeer.repositories.FoodRepository;
import FoodSeer.service.impl.SafeMenuServiceImpl;

/**
 * The safe menu on the 31-dish seed menu, with no database.
 */
class SafeMenuServiceImplTest {

    private List<Food> menu;
    private SafeMenuServiceImpl service;

    @BeforeEach
    void setUp() {
        menu = SeedMenu.foods();
        final FoodRepository foods = mock(FoodRepository.class);
        when(foods.findByActiveTrue()).thenReturn(menu);
        service = new SafeMenuServiceImpl(foods);
    }

    private static User customer(final String restrictions, final String costPreference) {
        return User.builder().username("sam").dietaryRestrictions(restrictions).costPreference(costPreference).build();
    }

    private static List<String> names(final SafeMenuDto dto) {
        return dto.foods().stream().map(FoodDto::getFoodName).toList();
    }

    private static void assertCountsAddUp(final SafeMenuDto dto) {
        assertEquals(dto.menuSize(), dto.foods().size() + dto.hiddenForAllergens() + dto.hiddenOutOfStock()
                + dto.hiddenOverBudget(), "every dish is shown or counted once");
    }

    @Test
    void nothingSavedShowsTheWholeInStockMenu() {
        final SafeMenuDto dto = service.getSafeMenuFor(customer(null, null));

        assertEquals(31, dto.menuSize());
        assertEquals(31, dto.foods().size());
        assertEquals(0, dto.hiddenForAllergens() + dto.hiddenOutOfStock() + dto.hiddenOverBudget());
        assertNull(dto.costPreference());
        assertNull(dto.dietaryRestrictions());
    }

    @Test
    void peanutsAndVeganHideEveryPeanutAndAnimalDish() {
        final SafeMenuDto dto = service.getSafeMenuFor(customer("peanuts, vegan", "no-limit"));

        assertEquals(List.of("COFFEE", "TEA", "BAGEL", "BANANA", "APPLE", "ORANGE JUICE", "GARDEN SALAD",
                "VEGETABLE SOUP", "VEGGIE BURGER", "TOFU BOWL", "QUINOA SALAD", "HUMMUS WRAP", "FRUIT SALAD"),
                names(dto));
        assertEquals(18, dto.hiddenForAllergens());
        assertEquals("peanuts, vegan", dto.dietaryRestrictions());
        assertCountsAddUp(dto);
    }

    @Test
    void pluralsAndGroupsMatchUnlikeTheOldExactFilter() {
        // "nuts" covers the PEANUTS and TREE-NUTS tags on GRANOLA BAR and COOKIES
        final List<String> shown = names(service.getSafeMenuFor(customer("nuts", null)));

        assertFalse(shown.contains("GRANOLA BAR"));
        assertFalse(shown.contains("COOKIES"));
        assertEquals(29, shown.size());
    }

    @Test
    void budgetHidesDishesOverTenDollars() {
        final SafeMenuDto dto = service.getSafeMenuFor(customer(null, "budget"));

        assertTrue(dto.foods().stream().allMatch(f -> f.getPrice() <= 10));
        assertTrue(names(dto).contains("GARDEN SALAD"), "exactly $10 is within budget");
        assertFalse(names(dto).contains("CAESAR SALAD"), "$11 is over");
        assertEquals("budget", dto.costPreference());
        assertCountsAddUp(dto);
    }

    @Test
    void premiumCustomersSeeTheWholeMenu() {
        final SafeMenuDto dto = service.getSafeMenuFor(customer(null, "premium"));

        assertEquals(31, dto.foods().size());
        assertTrue(names(dto).containsAll(List.of("LOBSTER", "SUSHI PLATTER", "RIBEYE")), "$30-$35 dishes are shown");
        assertEquals(0, dto.hiddenOverBudget());
    }

    @Test
    void outOfStockDishesAreHiddenAndCounted() {
        SeedMenu.byName(menu, "BANANA").setAmount(0);
        SeedMenu.byName(menu, "COOKIES").setAmount(0);

        final SafeMenuDto dto = service.getSafeMenuFor(customer("PEANUTS", null));

        assertFalse(names(dto).contains("BANANA"));
        assertEquals(1, dto.hiddenOutOfStock(), "BANANA; COOKIES is counted as an allergen instead");
        assertEquals(2, dto.hiddenForAllergens(), "GRANOLA BAR and COOKIES");
        assertCountsAddUp(dto);
    }

    @Test
    void anOldInvalidCostPreferenceMeansNoLimit() {
        final SafeMenuDto dto = service.getSafeMenuFor(customer(null, "LOW"));

        assertEquals(31, dto.foods().size());
        assertNull(dto.costPreference());
    }

    @Test
    void storedTiersInAnyCaseAreApplied() {
        final SafeMenuDto dto = service.getSafeMenuFor(customer(null, "MODERATE"));

        assertEquals("moderate", dto.costPreference());
        assertEquals(5, dto.hiddenOverBudget(), "STEAK, SALMON, LOBSTER, SUSHI PLATTER and RIBEYE are over $20");
    }
}
