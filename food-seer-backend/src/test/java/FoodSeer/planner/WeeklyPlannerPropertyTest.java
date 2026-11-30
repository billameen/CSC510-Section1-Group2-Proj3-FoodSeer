package FoodSeer.planner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import org.junit.jupiter.api.Test;

import FoodSeer.entity.Food;

/**
 * Plans 1,000 random weeks: random menus (inactive, out-of-stock and
 * unknown-calorie dishes included), random allergy profiles typed the way
 * people type them, random targets, caps, repeat limits, avoided, preferred
 * and skipped meals.
 *
 * <p>
 * Every plan must keep every hard rule. Whether a dish is unsafe is decided by
 * {@link #TAG_MEANS}, written without {@code AllergenMatcher}, so a matcher
 * mistake fails here instead of agreeing with itself.
 * </p>
 *
 * <p>
 * Half the menus also hide a known perfect week: allergen-free anchor dishes,
 * tagged for one meal type, whose calories are exactly that meal's share of
 * the target. A plan exists for those, so every day must be within 10%.
 * </p>
 */
class WeeklyPlannerPropertyTest {

    static final int CASES = 1000;
    /** Anchor ids start here, far from the random dishes' ids, which random avoid lists use. */
    static final long ANCHOR_IDS = 1000;
    static final LocalDate MONDAY = LocalDate.of(2026, 11, 30);

    static final String[] TAGS = { "PEANUTS", "TREE-NUTS", "MILK", "DAIRY", "LACTOSE", "EGGS", "FISH", "SHELLFISH",
        "WHEAT", "GLUTEN", "SOY", "SESAME", "MEAT", "CAFFEINE" };

    /** What each tag means, independent of the matcher. MEAT and CAFFEINE are not allergens here. */
    static final Map<String, String> TAG_MEANS = Map.ofEntries(Map.entry("PEANUTS", "PEANUT"),
            Map.entry("TREE-NUTS", "TREE NUT"), Map.entry("MILK", "MILK"), Map.entry("DAIRY", "MILK"),
            Map.entry("LACTOSE", "MILK"), Map.entry("EGGS", "EGG"), Map.entry("FISH", "FISH"),
            Map.entry("SHELLFISH", "SHELLFISH"), Map.entry("WHEAT", "WHEAT"), Map.entry("GLUTEN", "WHEAT"),
            Map.entry("SOY", "SOY"), Map.entry("SESAME", "SESAME"));

    /** A saved restriction, as typed, and the allergens it really means. */
    record Profile(String saved, Set<String> truth) {
    }

    static final List<Profile> PROFILES = List.of(new Profile(null, Set.of()), new Profile("", Set.of()),
            new Profile("PEANUTS", Set.of("PEANUT")), new Profile("peanut allergy", Set.of("PEANUT")),
            new Profile("allergic to peanuts", Set.of("PEANUT")), new Profile("nuts", Set.of("PEANUT", "TREE NUT")),
            new Profile("tree nuts", Set.of("TREE NUT")), new Profile("no dairy products", Set.of("MILK")),
            new Profile("lactose intolerant", Set.of("MILK")), new Profile("MILK, EGGS", Set.of("MILK", "EGG")),
            new Profile("egg whites", Set.of("EGG")), new Profile("shellfish", Set.of("SHELLFISH")),
            new Profile("fish", Set.of("FISH")), new Profile("gluten", Set.of("WHEAT")),
            new Profile("soy sauce", Set.of("SOY")), new Profile("tahini", Set.of("SESAME")),
            new Profile("Tree-Nut, eggs and sesame seeds", Set.of("TREE NUT", "EGG", "SESAME")),
            new Profile("gluten, dairy, soy, sesame, fish, shellfish, eggs, peanuts, tree nuts",
                    Set.of("WHEAT", "MILK", "SOY", "SESAME", "FISH", "SHELLFISH", "EGG", "PEANUT", "TREE NUT")));

    @Test
    void everyRandomPlanKeepsEveryHardRuleAndHitsTheTargetWhenItCan() {
        final WeeklyPlanner planner = new WeeklyPlanner();
        int planted = 0;
        int plannedDishes = 0;
        for (int i = 0; i < CASES; i++) {
            final Random random = new Random(1000L + i);
            final Profile profile = PROFILES.get(random.nextInt(PROFILES.size()));
            final boolean plant = i % 2 == 0;
            final PlanConstraints constraints = randomConstraints(random, plant);
            final List<Food> menu = randomMenu(random);
            final Set<Long> avoid = new HashSet<>(constraints.avoidFoodIds());
            if (plant) {
                menu.addAll(anchors(constraints, ANCHOR_IDS));
                planted++;
            }

            final List<Dish> dishes = WeeklyPlanner.eligibleDishes(menu, profile.saved(), constraints,
                    WeeklyPlannerPropertyTest::dishWithTags);
            final WeeklyPlanner.Result result = planner
                    .plan(new WeeklyPlanner.Input(MONDAY, dishes, constraints, Map.of(), i));
            final String context = "case " + i + " (" + profile.saved() + ", " + constraints + ")";

            for (final Map.Entry<MealSlot, List<Dish>> meal : result.meals().entrySet()) {
                for (final Dish dish : meal.getValue()) {
                    plannedDishes++;
                    final Food food = menu.stream().filter(f -> f.getId() == dish.id()).findFirst().orElseThrow();
                    assertTrue(food.isActive(), context + ": inactive " + food.getFoodName());
                    assertTrue(food.getAmount() > 0, context + ": out of stock " + food.getFoodName());
                    assertTrue(food.getCalories() != null, context + ": unknown calories " + food.getFoodName());
                    assertFalse(avoid.contains(dish.id()), context + ": avoided " + food.getFoodName());
                    for (final String tag : food.getAllergies()) {
                        final String allergen = TAG_MEANS.get(tag);
                        assertFalse(allergen != null && profile.truth().contains(allergen),
                                context + ": " + food.getFoodName() + " has " + tag);
                    }
                }
            }
            final Set<Long> allowed = new HashSet<>();
            dishes.forEach(d -> allowed.add(d.id()));
            WeeklyPlannerTest.assertHardRules(result, constraints, allowed);
            assertEquals(21, result.meals().size(), context);

            if (plant) {
                for (final PlanEvaluator.DayReport day : result.report().days()) {
                    assertEquals(PlanEvaluator.DayStatus.GREEN, day.status(),
                            context + ": " + day.date() + " has " + day.calories() + " of " + day.target());
                }
            }
        }
        assertEquals(CASES / 2, planted);
        assertTrue(plannedDishes > CASES * 10, "the random menus should produce real plans");
    }

    static Dish dishWithTags(final Food food) {
        final Dish plain = Dish.of(food);
        final Set<String> meals = MEAL_TYPES_BY_ID.getOrDefault(food.getId(), Set.of());
        return new Dish(plain.id(), plain.name(), plain.calories(), plain.price(), plain.rating(), meals,
                plain.allergens());
    }

    /** Meal-type tags for the current case's dishes (the Food entity gains them in a later change). */
    static final Map<Long, Set<String>> MEAL_TYPES_BY_ID = new java.util.HashMap<>();

    static PlanConstraints randomConstraints(final Random random, final boolean plant) {
        final int target = 1200 + random.nextInt(1801);
        final Integer cap = random.nextDouble() < 0.4 ? null : 100 + random.nextInt(501);
        final int maxRepeats = random.nextDouble() < 0.2 ? 1 : 2;
        final Set<String> skip = new LinkedHashSet<>();
        if (random.nextDouble() < 0.15) {
            skip.add(MealSlot.MEALS_IN_ORDER.get(random.nextInt(3)));
        }
        final Set<Long> avoid = new LinkedHashSet<>();
        final Set<Long> prefer = new LinkedHashSet<>();
        for (int k = random.nextInt(4); k > 0; k--) {
            avoid.add(1L + random.nextInt(18));
        }
        for (int k = random.nextInt(3); k > 0; k--) {
            prefer.add(1L + random.nextInt(18));
        }
        // A planted week costs at most 21 dollars, so any cap of 100 or more allows it.
        return new PlanConstraints(target, cap, maxRepeats, avoid, prefer, skip);
    }

    static List<Food> randomMenu(final Random random) {
        MEAL_TYPES_BY_ID.clear();
        final List<Food> menu = new ArrayList<>();
        final int size = 6 + random.nextInt(13);
        for (int d = 1; d <= size; d++) {
            final List<String> tags = new ArrayList<>();
            for (final String tag : TAGS) {
                if (random.nextDouble() < 0.12) {
                    tags.add(tag);
                }
            }
            final Food food = new Food("DISH " + d, random.nextDouble() < 0.12 ? 0 : 1 + random.nextInt(50),
                    1 + random.nextInt(35), tags);
            food.setId((long) d);
            food.setCalories(random.nextDouble() < 0.05 ? null : 30 + random.nextInt(771));
            food.setActive(random.nextDouble() >= 0.08);
            if (random.nextDouble() < 0.5) {
                final Set<String> meals = new LinkedHashSet<>();
                for (final String meal : MealSlot.MEALS_IN_ORDER) {
                    if (random.nextBoolean()) {
                        meals.add(meal);
                    }
                }
                if (meals.isEmpty()) {
                    meals.add(MealSlot.MEALS_IN_ORDER.get(random.nextInt(3)));
                }
                MEAL_TYPES_BY_ID.put(food.getId(), meals);
            }
            menu.add(food);
        }
        return menu;
    }

    /** Seven allergen-free dishes per meal type whose calories are exactly that meal's share of the target. */
    static List<Food> anchors(final PlanConstraints constraints, final long firstId) {
        final List<Food> anchors = new ArrayList<>();
        double activeShare = 0;
        for (final String meal : MealSlot.MEALS_IN_ORDER) {
            if (!constraints.skipMeals().contains(meal)) {
                activeShare += WeeklyPlanner.SHARE.get(meal);
            }
        }
        long id = firstId;
        for (final String meal : MealSlot.MEALS_IN_ORDER) {
            if (constraints.skipMeals().contains(meal)) {
                continue;
            }
            final int calories = (int) Math
                    .round(constraints.dailyCalorieTarget() * WeeklyPlanner.SHARE.get(meal) / activeShare);
            for (int k = 0; k < 7; k++) {
                final Food food = new Food("ANCHOR " + meal + " " + k, 50, 1, new ArrayList<>());
                food.setId(id++);
                food.setCalories(calories);
                MEAL_TYPES_BY_ID.put(food.getId(), Set.of(meal));
                anchors.add(food);
            }
        }
        return anchors;
    }
}
