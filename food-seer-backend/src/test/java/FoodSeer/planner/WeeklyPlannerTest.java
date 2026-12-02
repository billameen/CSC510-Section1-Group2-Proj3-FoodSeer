package FoodSeer.planner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IntSummaryStatistics;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;

import FoodSeer.entity.Food;
import FoodSeer.planner.PlanEvaluator.DayStatus;

class WeeklyPlannerTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 30);
    private final WeeklyPlanner planner = new WeeklyPlanner();

    private static List<Dish> dishes(final List<Food> menu, final String restrictions,
            final PlanConstraints constraints) {
        return WeeklyPlanner.eligibleDishes(menu, restrictions, constraints, Dish::of);
    }

    private WeeklyPlanner.Result plan(final List<Food> menu, final String restrictions,
            final PlanConstraints constraints) {
        return plan(menu, restrictions, constraints, Map.of(), 42L);
    }

    private WeeklyPlanner.Result plan(final List<Food> menu, final String restrictions,
            final PlanConstraints constraints, final Map<MealSlot, List<Dish>> locked, final long seed) {
        return planner.plan(new WeeklyPlanner.Input(MONDAY, dishes(menu, restrictions, constraints), constraints,
                locked, seed));
    }

    /** Checks every hard rule on a finished plan. */
    static void assertHardRules(final WeeklyPlanner.Result result, final PlanConstraints constraints,
            final Set<Long> allowedIds) {
        final Map<Long, Integer> counts = new HashMap<>();
        List<Dish> previous = null;
        int cost = 0;
        for (final Map.Entry<MealSlot, List<Dish>> meal : result.meals().entrySet()) {
            final List<Dish> dishes = meal.getValue();
            assertTrue(dishes.size() <= WeeklyPlanner.MAX_DISHES_PER_MEAL, meal.getKey() + " has too many dishes");
            assertEquals(dishes.size(), dishes.stream().map(Dish::id).distinct().count(),
                    meal.getKey() + " repeats a dish within the meal");
            if (constraints.skipMeals().contains(meal.getKey().mealType())) {
                assertTrue(dishes.isEmpty(), meal.getKey() + " should be skipped");
                continue;
            }
            for (final Dish d : dishes) {
                assertTrue(allowedIds.contains(d.id()), d.name() + " is not allowed in this plan");
                assertTrue(d.fits(meal.getKey().mealType()), d.name() + " is not served at " + meal.getKey());
                counts.merge(d.id(), 1, Integer::sum);
                cost += d.price();
                if (previous != null) {
                    assertFalse(previous.stream().anyMatch(p -> p.id() == d.id()),
                            d.name() + " is in two meals in a row at " + meal.getKey());
                }
            }
            previous = dishes;
        }
        counts.forEach((id, n) -> assertTrue(n <= constraints.maxRepeats(), "dish " + id + " appears " + n + " times"));
        if (constraints.weeklyPriceCap() != null) {
            assertTrue(cost <= constraints.weeklyPriceCap(), "week costs " + cost);
        }
        assertEquals(cost, result.report().weeklyCost());
    }

    private static Set<Long> ids(final List<Dish> dishes) {
        final Set<Long> ids = new java.util.HashSet<>();
        dishes.forEach(d -> ids.add(d.id()));
        return ids;
    }

    @Test
    void plansAFullWeekOnTargetFromTheSeedMenu() {
        final List<Food> menu = SeedMenu.foods();
        final PlanConstraints constraints = PlanConstraints.of(2000, null);

        final WeeklyPlanner.Result result = plan(menu, null, constraints);

        assertEquals(21, result.meals().size());
        result.meals().forEach((slot, dishes) -> assertFalse(dishes.isEmpty(), slot + " is empty"));
        for (final PlanEvaluator.DayReport day : result.report().days()) {
            assertEquals(DayStatus.GREEN, day.status(), day.date() + " has " + day.calories() + " kcal");
            assertTrue(day.warnings().isEmpty(), day.warnings().toString());
        }
        assertFalse(result.report().hasWarnings());
        assertHardRules(result, constraints, ids(dishes(menu, null, constraints)));
    }

    @Test
    void theSeedMenusTagsKeepBreakfastFoodsAtBreakfastAndMainsAtDinner() {
        final List<Food> menu = SeedMenu.foods();
        final PlanConstraints constraints = PlanConstraints.of(2000, null);

        final WeeklyPlanner.Result result = plan(menu, null, constraints);

        result.meals().forEach((slot, dishes) -> {
            final List<String> names = SeedMenu.names(dishes);
            if (!slot.mealType().equals("BREAKFAST")) {
                assertFalse(names.contains("BAGEL") || names.contains("YOGURT"), slot + " " + names);
            }
            if (!slot.mealType().equals("DINNER")) {
                assertFalse(names.contains("STEAK") || names.contains("RIBEYE") || names.contains("SALMON"),
                        slot + " " + names);
            }
        });
        result.report().days().forEach(d -> assertEquals(DayStatus.GREEN, d.status(), d.date() + " " + d.calories()));
    }

    @Test
    void sameInputsGiveTheSamePlan() {
        final List<Food> menu = SeedMenu.foods();
        final PlanConstraints constraints = PlanConstraints.of(2200, 400);

        assertEquals(plan(menu, "PEANUTS", constraints).meals(), plan(menu, "PEANUTS", constraints).meals());
    }

    @Test
    void aDifferentSeedCanGiveADifferentPlan() {
        final List<Food> menu = SeedMenu.foods();
        final PlanConstraints constraints = PlanConstraints.of(2000, null);

        assertNotEquals(plan(menu, null, constraints, Map.of(), 1L).meals(),
                plan(menu, null, constraints, Map.of(), 2L).meals());
    }

    @Test
    void neverPlansADishWithASavedAllergen() {
        final List<Food> menu = SeedMenu.foods();
        final PlanConstraints constraints = PlanConstraints.of(2000, null);

        final WeeklyPlanner.Result result = plan(menu, "peanut allergy, no dairy products", constraints);

        for (final List<Dish> dishes : result.meals().values()) {
            for (final Dish d : dishes) {
                assertFalse(d.allergens().contains("PEANUTS"), d.name());
                assertFalse(d.allergens().contains("MILK") || d.allergens().contains("DAIRY"), d.name());
            }
        }
        assertHardRules(result, constraints, ids(dishes(menu, "peanut allergy, no dairy products", constraints)));
    }

    @Test
    void neverPlansInactiveOutOfStockOrUnknownCalorieDishes() {
        final List<Food> menu = SeedMenu.foods();
        SeedMenu.byName(menu, "STEAK").setActive(false);
        SeedMenu.byName(menu, "PASTA").setAmount(0);
        SeedMenu.byName(menu, "BURRITO").setCalories(null);

        final WeeklyPlanner.Result result = plan(menu, null, PlanConstraints.of(2000, null));

        final List<String> planned = new ArrayList<>();
        result.meals().values().forEach(d -> planned.addAll(SeedMenu.names(d)));
        assertFalse(planned.contains("STEAK"));
        assertFalse(planned.contains("PASTA"));
        assertFalse(planned.contains("BURRITO"));
    }

    @Test
    void staysWithinTheWeeklyPriceCap() {
        final List<Food> menu = SeedMenu.foods();
        final PlanConstraints constraints = PlanConstraints.of(2000, 300);

        final WeeklyPlanner.Result result = plan(menu, null, constraints);

        assertTrue(result.report().weeklyCost() <= 300, "costs " + result.report().weeklyCost());
        assertHardRules(result, constraints, ids(dishes(menu, null, constraints)));
    }

    @Test
    void anImpossibleCapGivesWarningsNotAnError() {
        final List<Food> menu = SeedMenu.foods();
        final PlanConstraints constraints = PlanConstraints.of(2500, 40);

        final WeeklyPlanner.Result result = plan(menu, null, constraints);

        assertTrue(result.report().weeklyCost() <= 40);
        assertTrue(result.report().warnings().stream().anyMatch(w -> w.endsWith("within your $40 cap. A higher cap would help.")),
                result.report().warnings().toString());
        assertHardRules(result, constraints, ids(dishes(menu, null, constraints)));
    }

    @Test
    void aTightCapSpreadsTheShortfallInsteadOfStarvingSomeDays() {
        // Peanut and milk allergies leave mostly pricey dinners; $500 can't buy 2000 kcal every day.
        final List<Food> menu = SeedMenu.foods();
        final PlanConstraints constraints = PlanConstraints.of(2000, 500);

        final WeeklyPlanner.Result result = plan(menu, "PEANUTS, MILK", constraints);

        assertTrue(result.report().weeklyCost() <= 500);
        final IntSummaryStatistics days = result.report().days().stream()
                .mapToInt(PlanEvaluator.DayReport::calories).summaryStatistics();
        assertTrue(days.getMax() - days.getMin() < 300, "days range from " + days.getMin() + " to " + days.getMax());
        assertTrue(days.getMin() >= 1500, "no day falls below 75% of the target: " + days.getMin());
        assertHardRules(result, constraints, ids(dishes(menu, "PEANUTS, MILK", constraints)));
    }

    @Test
    void tooFewSafeDishesGiveWarningsAndNoUnsafeDish() {
        final List<Food> menu = SeedMenu.foods();
        final String many = "gluten, dairy, soy, sesame, fish, shellfish, eggs, peanuts, tree nuts";
        final PlanConstraints constraints = PlanConstraints.of(2000, null);

        final WeeklyPlanner.Result result = plan(menu, many, constraints);

        assertTrue(result.report().hasWarnings());
        assertTrue(result.report().warnings().stream().anyMatch(w -> w.contains("safe for your allergies")),
                result.report().warnings().toString());
        assertHardRules(result, constraints, ids(dishes(menu, many, constraints)));
    }

    @Test
    void anEmptyMenuGivesAnEmptyPlanWithWarnings() {
        final WeeklyPlanner.Result result = plan(List.of(), null, PlanConstraints.of(2000, null));

        result.meals().values().forEach(d -> assertTrue(d.isEmpty()));
        result.report().days().forEach(d -> assertEquals(DayStatus.RED, d.status()));
    }

    @Test
    void skippedMealsStayEmptyAndTheOtherMealsCarryTheTarget() {
        final List<Food> menu = SeedMenu.foods();
        final PlanConstraints constraints = new PlanConstraints(1800, null, 2, Set.of(), Set.of(),
                Set.of("BREAKFAST"));

        final WeeklyPlanner.Result result = plan(menu, null, constraints);

        result.meals().forEach((slot, dishes) -> {
            if (slot.mealType().equals("BREAKFAST")) {
                assertTrue(dishes.isEmpty());
            }
        });
        result.report().days().forEach(d -> assertEquals(DayStatus.GREEN, d.status(), d.date() + " " + d.calories()));
        assertHardRules(result, constraints, ids(dishes(menu, null, constraints)));
    }

    @Test
    void avoidedDishesAreNeverPlannedAndPreferredOnesAre() {
        final List<Food> menu = SeedMenu.foods();
        final long tofu = SeedMenu.byName(menu, "TOFU BOWL").getId();
        final long cake = SeedMenu.byName(menu, "CHOCOLATE CAKE").getId();
        final PlanConstraints constraints = new PlanConstraints(2000, null, 2, Set.of(cake), Set.of(tofu), Set.of());

        final WeeklyPlanner.Result result = plan(menu, null, constraints);

        final List<Long> planned = new ArrayList<>();
        result.meals().values().forEach(d -> d.forEach(x -> planned.add(x.id())));
        assertFalse(planned.contains(cake));
        assertTrue(planned.contains(tofu));
    }

    @Test
    void maxRepeatsOfOneMeansEveryDishAtMostOnce() {
        final List<Food> menu = SeedMenu.foods();
        final PlanConstraints constraints = new PlanConstraints(1600, null, 1, Set.of(), Set.of(), Set.of());

        final WeeklyPlanner.Result result = plan(menu, null, constraints);

        assertHardRules(result, constraints, ids(dishes(menu, null, constraints)));
    }

    @Test
    void lockedMealsAreKeptExactly() {
        final List<Food> menu = SeedMenu.foods();
        final PlanConstraints constraints = PlanConstraints.of(2000, null);
        final MealSlot wednesdayDinner = new MealSlot(MONDAY.plusDays(2), "DINNER");
        final List<Dish> locked = List.of(Dish.of(SeedMenu.byName(menu, "RIBEYE")),
                Dish.of(SeedMenu.byName(menu, "GARDEN SALAD")));

        for (final long seed : new long[] { 1, 2, 3 }) {
            final WeeklyPlanner.Result result = plan(menu, null, constraints, Map.of(wednesdayDinner, locked), seed);
            assertEquals(locked, result.meals().get(wednesdayDinner));
        }
    }

    @Test
    void mealTypeTagsAreRespected() {
        final List<Food> menu = SeedMenu.foods();
        final PlanConstraints constraints = PlanConstraints.of(2000, null);
        final List<Dish> tagged = new ArrayList<>();
        for (final Dish d : dishes(menu, null, constraints)) {
            final Set<String> meals = d.name().equals("BAGEL") ? Set.of("BREAKFAST")
                    : d.name().equals("RIBEYE") ? Set.of("DINNER") : Set.of();
            tagged.add(new Dish(d.id(), d.name(), d.calories(), d.price(), d.rating(), meals, d.allergens()));
        }

        final WeeklyPlanner.Result result = planner
                .plan(new WeeklyPlanner.Input(MONDAY, tagged, constraints, Map.of(), 7L));

        result.meals().forEach((slot, dishes) -> dishes.forEach(d -> assertTrue(d.fits(slot.mealType()),
                d.name() + " at " + slot)));
    }

    @Test
    void swapChangesOnlyThatMealAndKeepsTheRules() {
        final List<Food> menu = SeedMenu.foods();
        final PlanConstraints constraints = PlanConstraints.of(2000, 400);
        final WeeklyPlanner.Input input = new WeeklyPlanner.Input(MONDAY, dishes(menu, null, constraints),
                constraints, Map.of(), 5L);
        final WeeklyPlanner.Result result = planner.plan(input);
        final MealSlot tuesdayLunch = new MealSlot(MONDAY.plusDays(1), "LUNCH");

        final Optional<List<Dish>> swapped = planner.swap(input, result.meals(), tuesdayLunch);

        assertTrue(swapped.isPresent());
        assertNotEquals(ids(result.meals().get(tuesdayLunch)), ids(swapped.get()));
        final Map<MealSlot, List<Dish>> after = new java.util.LinkedHashMap<>(result.meals());
        after.put(tuesdayLunch, swapped.get());
        assertHardRules(new WeeklyPlanner.Result(after, PlanEvaluator.evaluate(views(after), 2000, 400, -1)),
                constraints, ids(input.dishes()));
    }

    @Test
    void swapWithNothingElseThatFitsGivesNothing() {
        final Food only = SeedMenu.byName(SeedMenu.foods(), "QUINOA SALAD");
        final PlanConstraints constraints = PlanConstraints.of(2000, null);
        final WeeklyPlanner.Input input = new WeeklyPlanner.Input(MONDAY, List.of(Dish.of(only)), constraints,
                Map.of(), 1L);
        final WeeklyPlanner.Result result = planner.plan(input);
        final MealSlot planned = result.meals().entrySet().stream().filter(e -> !e.getValue().isEmpty())
                .findFirst().orElseThrow().getKey();

        assertTrue(planner.swap(input, result.meals(), planned).isEmpty());
    }

    @Test
    void moveIsRefusedWhenTagsOrBackToBackRulesBreak() {
        final List<Food> menu = SeedMenu.foods();
        final Dish bagel = new Dish(3, "BAGEL", 250, 4, 0, Set.of("BREAKFAST"), List.of());
        final Dish salad = Dish.of(SeedMenu.byName(menu, "GARDEN SALAD"));
        final Dish soup = Dish.of(SeedMenu.byName(menu, "VEGETABLE SOUP"));
        final PlanConstraints constraints = PlanConstraints.of(2000, null);
        final WeeklyPlanner.Input input = new WeeklyPlanner.Input(MONDAY, List.of(bagel, salad, soup), constraints,
                Map.of(), 1L);
        final MealSlot mondayBreakfast = new MealSlot(MONDAY, "BREAKFAST");
        final MealSlot mondayLunch = new MealSlot(MONDAY, "LUNCH");
        final MealSlot mondayDinner = new MealSlot(MONDAY, "DINNER");
        final MealSlot tuesdayLunch = new MealSlot(MONDAY.plusDays(1), "LUNCH");
        final Map<MealSlot, List<Dish>> current = new HashMap<>();
        current.put(mondayBreakfast, List.of(bagel));
        current.put(mondayLunch, List.of(salad));
        current.put(mondayDinner, List.of(soup));
        current.put(tuesdayLunch, List.of(soup));

        assertTrue(planner.moveProblems(input, current, mondayBreakfast, tuesdayLunch).stream()
                .anyMatch(p -> p.contains("BAGEL isn't served at lunch")));
        assertTrue(planner.moveProblems(input, current, mondayLunch, tuesdayLunch).stream()
                .anyMatch(p -> p.contains("two meals in a row")));
        assertTrue(planner.moveProblems(input, current, mondayLunch, mondayLunch).isEmpty());
    }

    @Test
    void constraintsRejectNonsense() {
        assertThrows(IllegalArgumentException.class, () -> PlanConstraints.of(100, null));
        assertThrows(IllegalArgumentException.class, () -> PlanConstraints.of(2000, 0));
        assertThrows(IllegalArgumentException.class,
                () -> new PlanConstraints(2000, null, 3, Set.of(), Set.of(), Set.of()));
        assertThrows(IllegalArgumentException.class, () -> new PlanConstraints(2000, null, 2, Set.of(), Set.of(),
                Set.of("BREAKFAST", "LUNCH", "DINNER")));
        assertThrows(IllegalArgumentException.class, () -> new MealSlot(MONDAY, "BRUNCH"));
    }

    @Test
    void dayStatusIsGreenWithinTenAmberWithinTwentyRedBeyond() {
        assertEquals(DayStatus.GREEN, PlanEvaluator.status(2200, 2000));
        assertEquals(DayStatus.GREEN, PlanEvaluator.status(1800, 2000));
        assertEquals(DayStatus.AMBER, PlanEvaluator.status(2350, 2000));
        assertEquals(DayStatus.RED, PlanEvaluator.status(1500, 2000));
    }

    static List<PlanEvaluator.Meal> views(final Map<MealSlot, List<Dish>> meals) {
        final List<PlanEvaluator.Meal> views = new ArrayList<>();
        meals.forEach((slot, dishes) -> views.add(new PlanEvaluator.Meal(slot,
                dishes.stream().mapToInt(Dish::calories).sum(), dishes.stream().mapToInt(Dish::price).sum(),
                dishes.size(), false)));
        return views;
    }
}
