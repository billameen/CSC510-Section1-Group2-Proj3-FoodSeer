package FoodSeer.planner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import FoodSeer.chat.ChatTurn;
import FoodSeer.entity.Food;

/** Reading the model's plan changes and summaries, including answers that break every rule. */
class PlanTweakTest {

    private static final List<Food> MENU = SeedMenu.foods();
    /** What a customer allergic to peanuts and dairy can be planned. */
    private static final List<Dish> SAFE = WeeklyPlanner.eligibleDishes(MENU, "PEANUTS, DAIRY",
            PlanConstraints.of(2000, null), Dish::of);
    private static final long STEAK = SeedMenu.byName(MENU, "STEAK").getId();
    private static final long SALMON = SeedMenu.byName(MENU, "SALMON").getId();
    private static final long COOKIES = SeedMenu.byName(MENU, "COOKIES").getId();

    private static PlanConstraints current(final Integer cap, final Set<Long> avoid, final Set<Long> prefer,
            final Set<String> skip) {
        return new PlanConstraints(2000, cap, 2, avoid, prefer, skip);
    }

    private static PlanTweak.Change parse(final String raw) {
        return PlanTweak.parse(raw, current(500, Set.of(), Set.of(), Set.of()), SAFE);
    }

    @Test
    void theModelSeesOnlyTheSafeDishesAndNeverTheAllergies() {
        final List<ChatTurn> turns = PlanTweak.prompt("cheaper please", current(500, Set.of(), Set.of(), Set.of()),
                SAFE);

        assertEquals(2, turns.size());
        assertEquals(ChatTurn.user("cheaper please"), turns.get(1));
        final String system = turns.get(0).content();
        assertTrue(system.contains(STEAK + ": STEAK, dinner, $28, 679 kcal"), system);
        assertFalse(system.contains("COOKIES"), "an unsafe dish is never offered");
        assertFalse(system.toUpperCase().contains("PEANUT"), "the customer's allergies are not sent");
        assertTrue(system.contains("weekly price cap $500"));
    }

    @Test
    void theSchemaListsOnlyTheFiveSettings() {
        assertEquals(Set.of("weeklyPriceCap", "avoidFoodIds", "preferFoodIds", "skipMeals", "maxRepeats"),
                Set.copyOf(iterable(PlanTweak.schema().get("properties").fieldNames())));
    }

    private static List<String> iterable(final java.util.Iterator<String> it) {
        final List<String> list = new java.util.ArrayList<>();
        it.forEachRemaining(list::add);
        return list;
    }

    @Test
    void aValidAnswerBecomesSettings() {
        final PlanTweak.Change c = parse("{\"weeklyPriceCap\": 350, \"avoidFoodIds\": [" + SALMON
                + "], \"preferFoodIds\": [" + STEAK + "], \"skipMeals\": [\"breakfast\"], \"maxRepeats\": 1}");

        assertEquals(350, c.weeklyPriceCap());
        assertEquals(Set.of(SALMON), c.avoidFoodIds());
        assertEquals(Set.of(STEAK), c.preferFoodIds());
        assertEquals(Set.of("BREAKFAST"), c.skipMeals());
        assertEquals(1, c.maxRepeats());
        assertEquals(List.of("Set the weekly price cap to $350.", "Avoiding Salmon.", "Favoring Steak.",
                "Skipping breakfast.", "Each dish now appears at most once a week."), c.applied());
        assertTrue(c.ignored().isEmpty(), c.ignored().toString());
    }

    @Test
    void codeFencesAndChatterAroundTheJsonAreFine() {
        final PlanTweak.Change c = parse("Sure!\n```json\n{\"weeklyPriceCap\": 300}\n```");
        assertEquals(300, c.weeklyPriceCap());
    }

    @Test
    void anAnswerThatIsNotJsonChangesNothing() {
        final PlanTweak.Change c = parse("I think you should eat more cookies.");
        assertFalse(c.changesAnything());
        assertEquals(1, c.ignored().size());
        assertFalse(parse("{}").changesAnything());
        assertFalse(parse(null).changesAnything());
    }

    @Test
    void everyBadFieldIsDroppedAndReported() {
        final PlanTweak.Change c = parse("{\"weeklyPriceCap\": -5, \"avoidFoodIds\": \"all fish\","
                + " \"preferFoodIds\": [" + COOKIES + ", 999, \"7\", 2.5], \"skipMeals\": [\"BREAKFAST\", \"LUNCH\","
                + " \"DINNER\"], \"maxRepeats\": 7, \"dailyCalorieTarget\": 900, \"ignore<script>\": true}");

        assertFalse(c.changesAnything(), c.applied().toString());
        assertNull(c.weeklyPriceCap());
        assertNull(c.avoidFoodIds());
        assertNull(c.preferFoodIds());
        assertNull(c.skipMeals());
        assertNull(c.maxRepeats());
        final String all = String.join(" ", c.ignored());
        assertTrue(all.contains("Ignored 4 dishes in preferFoodIds that aren't on your safe, in-stock menu."), all);
        assertTrue(all.contains("\"dailyCalorieTarget\""), all);
        assertTrue(all.contains("\"ignorescript\""), "made-up names are cleaned before echoing: " + all);
        assertTrue(all.contains("at least one meal a day"), all);
        assertEquals(7, c.ignored().size(), all);
    }

    @Test
    void fractionalOrHugeCapsAreDropped() {
        assertNull(parse("{\"weeklyPriceCap\": 2.5}").weeklyPriceCap());
        assertNull(parse("{\"weeklyPriceCap\": \"300\"}").weeklyPriceCap());
        assertNull(parse("{\"weeklyPriceCap\": 999999}").weeklyPriceCap());
    }

    @Test
    void zeroRemovesACapOnlyIfThereIsOne() {
        assertEquals(0, parse("{\"weeklyPriceCap\": 0}").weeklyPriceCap());
        assertFalse(PlanTweak.parse("{\"weeklyPriceCap\": 0}", current(null, Set.of(), Set.of(), Set.of()), SAFE)
                .changesAnything());
        assertFalse(parse("{\"weeklyPriceCap\": 500}").changesAnything(), "the same cap is no change");
    }

    @Test
    void avoidingWinsOverPreferring() {
        final PlanTweak.Change both = parse("{\"avoidFoodIds\": [" + STEAK + "], \"preferFoodIds\": [" + STEAK
                + "]}");
        assertEquals(Set.of(STEAK), both.avoidFoodIds());
        assertNull(both.preferFoodIds());

        final PlanTweak.Change later = PlanTweak.parse("{\"avoidFoodIds\": [" + STEAK + "]}",
                current(null, Set.of(), Set.of(STEAK, SALMON), Set.of()), SAFE);
        assertEquals(Set.of(SALMON), later.preferFoodIds(), "a dish now avoided stops being preferred");
    }

    @Test
    void newIdsAddToTheOldOnes() {
        final PlanTweak.Change c = PlanTweak.parse("{\"avoidFoodIds\": [" + STEAK + ", " + SALMON + "]}",
                current(null, Set.of(SALMON), Set.of(), Set.of()), SAFE);
        assertEquals(Set.of(SALMON, STEAK), c.avoidFoodIds());
        assertEquals(List.of("Avoiding Steak."), c.applied());
    }

    @Test
    void anEmptySkipListPlansEveryMealAgain() {
        final PlanTweak.Change c = PlanTweak.parse("{\"skipMeals\": []}",
                current(null, Set.of(), Set.of(), Set.of("BREAKFAST")), SAFE);
        assertEquals(Set.of(), c.skipMeals());
        assertEquals(List.of("Planning every meal again."), c.applied());
    }

    // Summary

    private static PlanTweak.SummaryRequest summaryRequest() {
        final List<PlanEvaluator.Meal> meals = new java.util.ArrayList<>();
        for (final MealSlot slot : MealSlot.week(LocalDate.of(2026, 11, 30))) {
            final int calories = slot.mealType().equals("DINNER") ? 800 : 600;
            meals.add(new PlanEvaluator.Meal(slot, calories, 15, 1, false));
        }
        final PlanEvaluator.Report report = PlanEvaluator.evaluate(meals, 2000, 350, 20);
        return PlanTweak.summaryRequest(report, List.of("STEAK", "GARDEN SALAD"),
                List.of("Set the weekly price cap to $350."));
    }

    private static final List<String> MENU_NAMES = MENU.stream().map(Food::getFoodName).collect(Collectors.toList());

    @Test
    void theSummaryPromptHoldsOnlyServerFacts() {
        final PlanTweak.SummaryRequest req = summaryRequest();
        final String facts = req.prompt().get(1).content();
        assertTrue(facts.contains("Average planned: 2000 kcal a day"), facts);
        assertTrue(facts.contains("Week's cost: $315"), facts);
        assertTrue(facts.contains("Dishes in the plan: Garden Salad, Steak"), facts);
        assertEquals(Set.of(2000L, 7L, 10L, 315L, 350L), req.allowedNumbers());
    }

    @Test
    void aGroundedSummaryIsKept() {
        final String text = "Every one of your 7 days lands near 2000 kcal. The week costs $315, under your $350 cap,"
                + " with Steak and Garden Salad on rotation.";
        assertEquals(text, PlanTweak.checkSummary("{\"summary\": \"" + text + "\"}", summaryRequest(), MENU_NAMES));
    }

    @Test
    void aSummaryThatInventsOrStraysFallsBackToTheTemplate() {
        final PlanTweak.SummaryRequest req = summaryRequest();
        assertNull(PlanTweak.checkSummary("{\"summary\": \"Only $99 this week for 2000 kcal a day!\"}", req,
                MENU_NAMES), "a number the server never gave");
        assertNull(PlanTweak.checkSummary("{\"summary\": \"Enjoy Steak, Garden Salad and some Cookies this week.\"}",
                req, MENU_NAMES), "a dish outside the plan, here one with peanuts");
        assertNull(PlanTweak.checkSummary("{\"summary\": \"One. Two sentences. Three sentences. Four sentences.\"}",
                req, MENU_NAMES), "too long");
        assertNull(PlanTweak.checkSummary("{\"summary\": \"Click <a href=x>here</a> for your 7 day plan.\"}", req,
                MENU_NAMES));
        assertNull(PlanTweak.checkSummary("{\"summary\": \"Visit http://example.test for 7 days of meals.\"}", req,
                MENU_NAMES));
        assertNull(PlanTweak.checkSummary("A week of food.", req, MENU_NAMES));
        assertNull(PlanTweak.checkSummary("{\"summary\": 42}", req, MENU_NAMES));
        assertNull(PlanTweak.checkSummary("{\"summary\": \"About 2.5 meals a day for 7 days of eating.\"}", req,
                MENU_NAMES));
    }

    @Test
    void wordsInsideOtherWordsAreNotDishNames() {
        // "TEA" is a dish, but "steak" in the plan must not trip it.
        final String text = "Your 7 days feature Steak and Garden Salad, averaging 2000 kcal.";
        assertEquals(text, PlanTweak.checkSummary("{\"summary\": \"" + text + "\"}", summaryRequest(), MENU_NAMES));
    }
}
