package FoodSeer.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import FoodSeer.chat.ChatSafetyFilter;
import FoodSeer.dto.FoodDto;
import FoodSeer.entity.Food;
import FoodSeer.entity.User;
import FoodSeer.planner.SeedMenu;
import FoodSeer.repositories.FoodRepository;
import FoodSeer.service.impl.SafeMenuServiceImpl;

/**
 * Milestone 1b (#19) acceptance: the AI assistant and {@code GET /api/foods/safe}
 * give the same answer for every seeded dish and the same customer, because
 * both use the one rule in {@link MenuSafety}.
 *
 * For each dish, the assistant's filter is asked about that one dish, as if
 * the model had suggested it, and the answer is compared with whether the safe
 * menu lists it. The customer's budget is "no-limit", because the assistant
 * mentions the budget to the model but does not filter on it.
 */
class SafeMenuAgreesWithChatTest {

    private static List<Food> menu;
    private static SafeMenuServiceImpl safeMenu;

    @BeforeAll
    static void setUp() {
        menu = SeedMenu.foods();
        // a few dishes sold out, so stock is compared too
        SeedMenu.byName(menu, "BANANA").setAmount(0);
        SeedMenu.byName(menu, "SALMON").setAmount(0);
        SeedMenu.byName(menu, "COOKIES").setAmount(0);
        final FoodRepository foods = mock(FoodRepository.class);
        when(foods.findByActiveTrue()).thenReturn(menu);
        safeMenu = new SafeMenuServiceImpl(foods);
    }

    @ParameterizedTest
    @ValueSource(strings = { "", "PEANUTS", "peanuts, vegan", "VEGETARIAN", "nuts", "TREE-NUTS",
        "no dairy products", "lactose intolerant", "MILK, EGGS, FISH", "shellfish", "fish", "gluten", "WHEAT",
        "SOY, SESAME", "allergic to peanuts", "MEAT", "whey" })
    void theAssistantAndTheSafeMenuAgreeOnEverySeededDish(final String restrictions) {
        final User customer = User.builder().username("sam").dietaryRestrictions(restrictions)
                .costPreference("no-limit").build();
        final Set<Long> listed = safeMenu.getSafeMenuFor(customer).foods().stream().map(FoodDto::getId)
                .collect(Collectors.toSet());

        for (final Food dish : menu) {
            final boolean assistantKeeps = !ChatSafetyFilter.filter(List.of(dish.getId()), menu, restrictions)
                    .safeFoods().isEmpty();
            assertEquals(assistantKeeps, listed.contains(dish.getId()),
                    dish.getFoodName() + " for \"" + restrictions + "\"");
        }
    }

    /** Guards against the comparison above passing because both sides hide nothing. */
    @ParameterizedTest
    @ValueSource(strings = { "peanuts, vegan" })
    void theComparisonIsNotTrivial(final String restrictions) {
        final User customer = User.builder().username("sam").dietaryRestrictions(restrictions).build();
        final int shown = safeMenu.getSafeMenuFor(customer).foods().size();

        assertTrue(shown > 0 && shown < menu.size(), "some dishes shown and some hidden, got " + shown);
    }
}
