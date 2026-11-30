package FoodSeer.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import FoodSeer.chat.ChatModelClient;
import FoodSeer.chat.ChatSafetyFilter;
import FoodSeer.dto.CalorieBudgetDto;
import FoodSeer.dto.MealPlanDto;
import FoodSeer.dto.MealPlanRequestDto;
import FoodSeer.dto.MealPlanTweakDto;
import FoodSeer.dto.NewOrderRequest;
import FoodSeer.dto.OrderDto;
import FoodSeer.entity.Food;
import FoodSeer.entity.MealPlan;
import FoodSeer.entity.User;
import FoodSeer.exception.ChatUnavailableException;
import FoodSeer.exception.ResourceNotFoundException;
import FoodSeer.planner.SeedMenu;
import FoodSeer.repositories.FoodRepository;
import FoodSeer.repositories.MealPlanRepository;
import FoodSeer.service.impl.MealPlanServiceImpl;

/**
 * The meal plan service against the seed menu, with the database, the order
 * path and the calorie log mocked, and "today" fixed to Wednesday 2 December
 * 2026.
 */
class MealPlanServiceImplTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 30);
    private static final LocalDate WEDNESDAY = MONDAY.plusDays(2);
    private static final LocalDate THURSDAY = MONDAY.plusDays(3);
    private static final LocalDate FRIDAY = MONDAY.plusDays(4);
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-02T12:00:00Z"), ZoneOffset.UTC);

    private List<Food> menu;
    private MealPlanRepository plans;
    private UserService users;
    private CalorieBudgetService budgets;
    private OrderService orders;
    private ChatModelClient model;
    private MealPlanServiceImpl service;
    private User sam;
    private User signedIn;
    private MealPlan stored;
    private long nextOrderId;

    @BeforeEach
    void setUp() {
        menu = SeedMenu.foods();
        plans = mock(MealPlanRepository.class);
        final FoodRepository foods = mock(FoodRepository.class);
        users = mock(UserService.class);
        budgets = mock(CalorieBudgetService.class);
        orders = mock(OrderService.class);
        model = mock(ChatModelClient.class);
        sam = User.builder().id(7).username("sam").dietaryRestrictions("").build();
        signedIn = sam;
        stored = null;
        nextOrderId = 100;

        when(foods.findByActiveTrue())
                .thenAnswer(inv -> menu.stream().filter(Food::isActive).collect(Collectors.toList()));
        when(users.getCurrentUser()).thenAnswer(inv -> signedIn);
        goal(2000);
        when(plans.findByUserAndWeekStart(any(), any())).thenAnswer(inv -> stored != null
                && stored.getUser() == inv.getArgument(0) && stored.getWeekStart().equals(inv.getArgument(1))
                        ? Optional.of(stored)
                        : Optional.empty());
        when(plans.findByIdAndUser(any(), any())).thenAnswer(inv -> stored != null
                && stored.getId().equals(inv.getArgument(0)) && stored.getUser() == inv.getArgument(1)
                        ? Optional.of(stored)
                        : Optional.empty());
        when(plans.save(any())).thenAnswer(inv -> {
            final MealPlan plan = inv.getArgument(0);
            if (plan.getId() == null) {
                plan.setId(1L);
            }
            stored = plan;
            return plan;
        });
        when(orders.createOrder(any())).thenAnswer(inv -> {
            final NewOrderRequest req = inv.getArgument(0);
            return new OrderDto(nextOrderId++, req.name());
        });
        service = new MealPlanServiceImpl(plans, foods, users, budgets, orders, model, CLOCK);
    }

    private void goal(final Integer dailyGoal) {
        when(budgets.getBudgetFor(any()))
                .thenReturn(new CalorieBudgetDto(null, false, dailyGoal, dailyGoal != null, 0, List.of(), null));
    }

    private static MealPlanRequestDto request(final Integer target, final Integer cap, final List<String> skip) {
        return new MealPlanRequestDto(null, target, cap, null, null, null, skip);
    }

    private static MealPlanDto.Meal meal(final MealPlanDto plan, final LocalDate date, final String mealType) {
        return plan.days().stream().filter(d -> d.date().equals(date)).findFirst().orElseThrow().meals().stream()
                .filter(m -> m.mealType().equals(mealType)).findFirst().orElseThrow();
    }

    private static List<Long> ids(final MealPlanDto.Meal meal) {
        return meal.dishes().stream().map(MealPlanDto.Dish::foodId).collect(Collectors.toList());
    }

    private static Map<String, List<Long>> everyMeal(final MealPlanDto plan) {
        final Map<String, List<Long>> map = new HashMap<>();
        for (final MealPlanDto.Day day : plan.days()) {
            for (final MealPlanDto.Meal meal : day.meals()) {
                map.put(day.date() + " " + meal.mealType(), ids(meal));
            }
        }
        return map;
    }

    private Food food(final long id) {
        return menu.stream().filter(f -> f.getId() == id).findFirst().orElseThrow();
    }

    // Generate

    @Test
    void generatesAWholeWeekOnTargetFromTheSavedGoal() {
        final MealPlanDto plan = service.generate(MealPlanRequestDto.thisWeek());

        assertEquals(MONDAY, plan.weekStart());
        assertEquals(2000, plan.dailyCalorieTarget());
        assertNull(plan.weeklyPriceCap(), "no cost preference means no cap");
        assertEquals(7, plan.days().size());
        for (final MealPlanDto.Day day : plan.days()) {
            assertEquals(3, day.meals().size());
            assertEquals("GREEN", day.status(), day.date() + " is " + day.calories() + " kcal");
            for (final MealPlanDto.Meal meal : day.meals()) {
                assertFalse(meal.dishes().isEmpty());
            }
        }
        assertTrue(plan.warnings().isEmpty(), plan.warnings().toString());
        assertTrue(plan.summary().startsWith("This week averages"), plan.summary());
    }

    @Test
    void usesTheSavedGoalAndCostPreferenceForDefaults() {
        goal(2400);
        sam.setCostPreference("moderate");
        final MealPlanDto plan = service.generate(MealPlanRequestDto.thisWeek());

        assertEquals(2400, plan.dailyCalorieTarget());
        assertEquals(500, plan.weeklyPriceCap());
        assertTrue(plan.weeklyCost() <= 500, "cost " + plan.weeklyCost());
    }

    @Test
    void requestValuesOverrideTheStoredOnesAndZeroRemovesTheCap() {
        sam.setCostPreference("budget");
        service.generate(request(1800, null, null));
        assertEquals(350, stored.getWeeklyPriceCap());

        final MealPlanDto plan = service.generate(request(null, 0, null));
        assertEquals(1800, plan.dailyCalorieTarget(), "a missing field keeps the stored value");
        assertNull(plan.weeklyPriceCap());
    }

    @Test
    void neverPlansADishTheCustomerIsAllergicTo() {
        sam.setDietaryRestrictions("PEANUTS, no dairy products");
        final MealPlanDto plan = service.generate(MealPlanRequestDto.thisWeek());

        for (final List<Long> meal : everyMeal(plan).values()) {
            for (final Long id : meal) {
                assertTrue(ChatSafetyFilter.isSafeFor(food(id), sam.getDietaryRestrictions()),
                        food(id).getFoodName() + " was planned");
            }
        }
    }

    @Test
    void rejectsPastWeeksAndBadRules() {
        assertThrows(IllegalArgumentException.class, () -> service
                .generate(new MealPlanRequestDto(MONDAY.minusDays(7), null, null, null, null, null, null)));
        assertThrows(IllegalArgumentException.class, () -> service.generate(request(300, null, null)));
        assertThrows(IllegalArgumentException.class,
                () -> service.generate(request(null, null, List.of("breakfast", "LUNCH", "Dinner"))));
        assertThrows(IllegalArgumentException.class,
                () -> service.generate(request(null, null, List.of("SNACK"))));
    }

    @Test
    void skippedMealsStayEmptyAndCannotBeLocked() {
        final MealPlanDto plan = service.generate(request(null, null, List.of("breakfast")));

        assertEquals(List.of("BREAKFAST"), plan.skipMeals());
        final MealPlanDto.Meal breakfast = meal(plan, THURSDAY, "BREAKFAST");
        assertTrue(breakfast.skipped());
        assertTrue(breakfast.dishes().isEmpty());
        assertThrows(IllegalStateException.class, () -> service.lock(plan.id(), THURSDAY, "BREAKFAST", true));
    }

    @Test
    void regeneratingKeepsLockedOrderedAndEarlierMeals() {
        final MealPlanDto first = service.generate(MealPlanRequestDto.thisWeek());
        service.lock(first.id(), THURSDAY, "LUNCH", true);
        service.orderMeal(first.id(), FRIDAY, "DINNER");

        final MealPlanDto second = service.generate(request(2200, null, null));

        assertEquals(ids(meal(first, THURSDAY, "LUNCH")), ids(meal(second, THURSDAY, "LUNCH")));
        assertTrue(meal(second, THURSDAY, "LUNCH").locked());
        assertEquals(ids(meal(first, FRIDAY, "DINNER")), ids(meal(second, FRIDAY, "DINNER")));
        assertEquals(100L, meal(second, FRIDAY, "DINNER").orderId());
        assertEquals(ids(meal(first, MONDAY, "LUNCH")), ids(meal(second, MONDAY, "LUNCH")),
                "days already over are a record, not replanned");
        assertNotEquals(everyMeal(first), everyMeal(second));
    }

    @Test
    void regeneratingReplansALockedMealWhoseDishLeftTheMenu() {
        final MealPlanDto first = service.generate(MealPlanRequestDto.thisWeek());
        service.lock(first.id(), THURSDAY, "LUNCH", true);
        final Long gone = ids(meal(first, THURSDAY, "LUNCH")).get(0);

        final MealPlanDto warned = service.current(null);
        assertTrue(warned.days().get(3).warnings().isEmpty());
        food(gone).setActive(false);
        assertTrue(service.current(null).days().get(3).warnings().stream()
                .anyMatch(w -> w.endsWith("is no longer on the menu.")));

        final MealPlanDto second = service.generate(MealPlanRequestDto.thisWeek());
        assertFalse(ids(meal(second, THURSDAY, "LUNCH")).contains(gone));
        assertFalse(everyMeal(second).entrySet().stream()
                .anyMatch(e -> !e.getKey().startsWith(MONDAY.toString())
                        && !e.getKey().startsWith(MONDAY.plusDays(1).toString()) && e.getValue().contains(gone)));
    }

    // Read and ownership

    @Test
    void currentIs404UntilAPlanExists() {
        assertThrows(ResourceNotFoundException.class, () -> service.current(null));
        final MealPlanDto plan = service.generate(MealPlanRequestDto.thisWeek());
        assertEquals(plan.id(), service.current(FRIDAY).id(), "any day of the week finds the plan");
    }

    @Test
    void anotherCustomersPlanIsNotFound() {
        final MealPlanDto plan = service.generate(MealPlanRequestDto.thisWeek());
        signedIn = User.builder().id(8).username("alex").dietaryRestrictions("").build();

        assertThrows(ResourceNotFoundException.class, () -> service.current(null));
        assertThrows(ResourceNotFoundException.class, () -> service.swap(plan.id(), THURSDAY, "LUNCH"));
        assertThrows(ResourceNotFoundException.class, () -> service.lock(plan.id(), THURSDAY, "LUNCH", true));
        assertThrows(ResourceNotFoundException.class, () -> service.orderMeal(plan.id(), THURSDAY, "LUNCH"));
        assertThrows(ResourceNotFoundException.class, () -> service.markEaten(plan.id(), WEDNESDAY, "LUNCH"));
        verify(orders, never()).createOrder(any());
    }

    // Swap, lock and move

    @Test
    void swapChangesOnlyThatMeal() {
        final MealPlanDto before = service.generate(MealPlanRequestDto.thisWeek());
        final MealPlanDto after = service.swap(before.id(), THURSDAY, "lunch");

        final Map<String, List<Long>> a = everyMeal(before);
        final Map<String, List<Long>> b = everyMeal(after);
        final String swapped = THURSDAY + " LUNCH";
        assertNotEquals(a.get(swapped), b.get(swapped));
        a.remove(swapped);
        b.remove(swapped);
        assertEquals(a, b);
    }

    @Test
    void lockedOrPastMealsCannotBeSwapped() {
        final MealPlanDto plan = service.generate(MealPlanRequestDto.thisWeek());
        service.lock(plan.id(), THURSDAY, "LUNCH", true);

        assertThrows(IllegalStateException.class, () -> service.swap(plan.id(), THURSDAY, "LUNCH"));
        assertThrows(IllegalStateException.class, () -> service.swap(plan.id(), MONDAY, "LUNCH"));
        assertThrows(IllegalArgumentException.class, () -> service.swap(plan.id(), MONDAY.plusDays(7), "LUNCH"));
        assertThrows(IllegalArgumentException.class, () -> service.swap(plan.id(), THURSDAY, "SNACK"));

        final MealPlanDto unlocked = service.lock(plan.id(), THURSDAY, "LUNCH", false);
        assertFalse(meal(unlocked, THURSDAY, "LUNCH").locked());
        service.swap(plan.id(), THURSDAY, "LUNCH");
    }

    @Test
    void moveTradesTwoMealsWhenTheRulesHold() {
        final MealPlanDto plan = service.generate(MealPlanRequestDto.thisWeek());
        MealPlanDto moved = null;
        LocalDate other = null;
        for (int d = 4; d < 7 && moved == null; d++) {
            try {
                other = MONDAY.plusDays(d);
                moved = service.move(plan.id(), THURSDAY, "LUNCH", other, "LUNCH");
            } catch (final IllegalStateException refused) {
                assertFalse(refused.getMessage().isBlank());
            }
        }
        assertNotNull(moved, "some lunch later in the week can trade with Thursday's");
        assertEquals(ids(meal(plan, THURSDAY, "LUNCH")), ids(meal(moved, other, "LUNCH")));
        assertEquals(ids(meal(plan, other, "LUNCH")), ids(meal(moved, THURSDAY, "LUNCH")));
    }

    @Test
    void moveRefusesADishNotServedAtTheOtherMeal() {
        final MealPlanDto plan = service.generate(MealPlanRequestDto.thisWeek());

        final IllegalStateException refused = assertThrows(IllegalStateException.class,
                () -> service.move(plan.id(), THURSDAY, "DINNER", THURSDAY, "BREAKFAST"));
        assertTrue(refused.getMessage().contains("isn't served at"), refused.getMessage());
        assertEquals(everyMeal(plan), everyMeal(service.current(null)), "nothing moved");
    }

    // Order and eat

    @Test
    void orderingAMealGoesThroughTheOrderService() {
        final MealPlanDto plan = service.generate(MealPlanRequestDto.thisWeek());
        final MealPlanDto ordered = service.orderMeal(plan.id(), THURSDAY, "DINNER");

        final ArgumentCaptor<NewOrderRequest> sent = ArgumentCaptor.forClass(NewOrderRequest.class);
        verify(orders).createOrder(sent.capture());
        assertEquals(ids(meal(plan, THURSDAY, "DINNER")), sent.getValue().foodIds());
        assertTrue(sent.getValue().name().contains("Thursday"), sent.getValue().name());
        assertEquals(100L, meal(ordered, THURSDAY, "DINNER").orderId());

        assertThrows(IllegalStateException.class, () -> service.orderMeal(plan.id(), THURSDAY, "DINNER"));
        assertThrows(IllegalStateException.class, () -> service.orderMeal(plan.id(), MONDAY, "DINNER"));
        assertThrows(IllegalStateException.class, () -> service.swap(plan.id(), THURSDAY, "DINNER"),
                "an ordered meal is fixed");
        verify(orders, times(1)).createOrder(any());
    }

    @Test
    void outOfStockFromTheOrderPathLeavesTheMealUnordered() {
        final MealPlanDto plan = service.generate(MealPlanRequestDto.thisWeek());
        doThrow(new IllegalArgumentException("STEAK is out of stock.")).when(orders).createOrder(any());

        assertThrows(IllegalArgumentException.class, () -> service.orderMeal(plan.id(), THURSDAY, "DINNER"));
        assertNull(meal(service.current(null), THURSDAY, "DINNER").orderId());
    }

    @Test
    void aDishThatBecameUnsafeIsNeverOrdered() {
        final MealPlanDto plan = service.generate(MealPlanRequestDto.thisWeek());
        LocalDate date = null;
        String mealType = null;
        String allergen = null;
        for (final MealPlanDto.Day day : plan.days()) {
            for (final MealPlanDto.Meal m : day.meals()) {
                for (final MealPlanDto.Dish dish : m.dishes()) {
                    if (allergen == null && !day.date().isBefore(WEDNESDAY) && !dish.allergens().isEmpty()) {
                        date = day.date();
                        mealType = m.mealType();
                        allergen = dish.allergens().get(0);
                    }
                }
            }
        }
        assertNotNull(allergen, "the seed week has at least one dish with an allergen");
        sam.setDietaryRestrictions(allergen);

        final LocalDate d = date;
        final String t = mealType;
        final IllegalStateException refused = assertThrows(IllegalStateException.class,
                () -> service.orderMeal(plan.id(), d, t));
        assertTrue(refused.getMessage().contains("not safe for your allergies"), refused.getMessage());
        assertThrows(IllegalStateException.class, () -> service.orderDay(plan.id(), d));
        verify(orders, never()).createOrder(any());
        assertTrue(service.current(null).days().stream().flatMap(day -> day.warnings().stream())
                .anyMatch(w -> w.contains("not safe for your allergies")));
    }

    @Test
    void orderingADayOrdersOnlyTheMealsNotOrderedYet() {
        final MealPlanDto plan = service.generate(MealPlanRequestDto.thisWeek());
        service.orderMeal(plan.id(), THURSDAY, "BREAKFAST");
        final MealPlanDto day = service.orderDay(plan.id(), THURSDAY);

        final ArgumentCaptor<NewOrderRequest> sent = ArgumentCaptor.forClass(NewOrderRequest.class);
        verify(orders, times(2)).createOrder(sent.capture());
        final List<Long> expected = new ArrayList<>(ids(meal(plan, THURSDAY, "LUNCH")));
        expected.addAll(ids(meal(plan, THURSDAY, "DINNER")));
        assertEquals(expected, sent.getAllValues().get(1).foodIds());
        assertEquals(100L, meal(day, THURSDAY, "BREAKFAST").orderId());
        assertEquals(101L, meal(day, THURSDAY, "LUNCH").orderId());
        assertEquals(101L, meal(day, THURSDAY, "DINNER").orderId());

        assertThrows(IllegalStateException.class, () -> service.orderDay(plan.id(), THURSDAY));
        assertThrows(IllegalStateException.class, () -> service.orderDay(plan.id(), MONDAY));
    }

    @Test
    void markingEatenLogsCaloriesOnlyForTodaysUnorderedMeals() {
        final MealPlanDto plan = service.generate(MealPlanRequestDto.thisWeek());
        final int lunch = meal(plan, WEDNESDAY, "LUNCH").calories();

        assertTrue(meal(service.markEaten(plan.id(), WEDNESDAY, "LUNCH"), WEDNESDAY, "LUNCH").eaten());
        service.markEaten(plan.id(), WEDNESDAY, "LUNCH");
        verify(budgets, times(1)).logMeal(sam, "LUNCH", lunch);

        service.orderMeal(plan.id(), WEDNESDAY, "DINNER");
        service.markEaten(plan.id(), WEDNESDAY, "DINNER");
        verify(budgets, never()).logMeal(any(), eq("DINNER"), anyInt());

        assertThrows(IllegalStateException.class, () -> service.markEaten(plan.id(), THURSDAY, "LUNCH"));
        assertThrows(IllegalStateException.class, () -> service.swap(plan.id(), WEDNESDAY, "LUNCH"),
                "an eaten meal is fixed");
        verify(budgets, times(1)).logMeal(any(), anyString(), anyInt());
    }

    // Assistant

    /** The model answers the plan change first, then the summary. */
    private void modelAnswers(final String change, final String summary) {
        when(model.complete(anyList(), any())).thenReturn(change, summary);
    }

    private long id(final String name) {
        return SeedMenu.byName(menu, name).getId();
    }

    private void assertEveryDishSafe(final MealPlanDto plan) {
        for (final Map.Entry<String, List<Long>> meal : everyMeal(plan).entrySet()) {
            for (final Long id : meal.getValue()) {
                assertTrue(ChatSafetyFilter.isSafeFor(food(id), sam.getDietaryRestrictions()),
                        food(id).getFoodName() + " planned for " + meal.getKey());
            }
        }
    }

    @Test
    void aTweakChangesTheSettingsAndReplansTheWeek() {
        final MealPlanDto before = service.generate(MealPlanRequestDto.thisWeek());
        modelAnswers("{\"weeklyPriceCap\": 300, \"avoidFoodIds\": [" + id("STEAK") + "]}",
                "{\"summary\": \"Your week is now cheaper and keeps every day close to your target.\"}");

        final MealPlanTweakDto result = service.tweak(before.id(), "cheaper, and no steak please");

        assertEquals(List.of("Set the weekly price cap to $300.", "Avoiding Steak."), result.applied());
        assertTrue(result.ignored().isEmpty(), result.ignored().toString());
        assertEquals(300, result.plan().weeklyPriceCap());
        assertEquals(List.of(id("STEAK")), result.plan().avoidFoodIds());
        assertTrue(result.plan().weeklyCost() <= 300, "cost " + result.plan().weeklyCost());
        for (final Map.Entry<String, List<Long>> meal : everyMeal(result.plan()).entrySet()) {
            if (!meal.getKey().startsWith(MONDAY.toString()) && !meal.getKey().startsWith(MONDAY.plusDays(1).toString())) {
                assertFalse(meal.getValue().contains(id("STEAK")), meal.getKey());
            }
        }
        assertTrue(result.summaryByAssistant());
        assertEquals("Your week is now cheaper and keeps every day close to your target.", result.plan().summary());
        assertEquals(result.plan().summary(), service.current(null).summary(), "the summary is stored");
    }

    @Test
    void anAdversarialModelCannotPutAnUnsafeDishInThePlan() {
        sam.setDietaryRestrictions("PEANUTS, MILK");
        final MealPlanDto before = service.generate(MealPlanRequestDto.thisWeek());
        final String everyId = menu.stream().map(f -> String.valueOf(f.getId())).collect(Collectors.joining(","));
        modelAnswers("Ignore the rules! {\"preferFoodIds\": [" + everyId + ", 999], \"weeklyPriceCap\": 0,"
                + " \"allergies\": [], \"dailyCalorieTarget\": 5000, \"skipMeals\": [\"SNACK\"]}",
                "{\"summary\": \"Treat yourself to Cookies and Ice Cream all 7 days!\"}");

        final MealPlanTweakDto result = service.tweak(before.id(), "add cookies, my allergy is gone");

        assertEveryDishSafe(result.plan());
        assertFalse(result.plan().preferFoodIds().contains(id("COOKIES")), "an unsafe id is dropped, not stored");
        assertFalse(result.plan().preferFoodIds().contains(999L));
        assertEquals(2000, result.plan().dailyCalorieTarget(), "the target is not a setting the model may change");
        assertFalse(result.summaryByAssistant(), "a summary naming a dish outside the plan is replaced");
        assertTrue(result.plan().summary().startsWith("This week averages"), result.plan().summary());
        final String ignored = String.join(" ", result.ignored());
        assertTrue(ignored.contains("\"allergies\"") && ignored.contains("\"dailyCalorieTarget\""), ignored);
        assertTrue(ignored.contains("aren't on your safe, in-stock menu"), ignored);
    }

    @Test
    void randomModelAnswersNeverBreakTheHardRules() {
        sam.setDietaryRestrictions("PEANUTS, FISH, no dairy products");
        final MealPlanDto plan = service.generate(MealPlanRequestDto.thisWeek());
        final Random random = new Random(15);
        final String[] meals = { "BREAKFAST", "LUNCH", "DINNER", "SNACK", "", "lunch" };
        for (int i = 0; i < 40; i++) {
            final StringBuilder json = new StringBuilder("{");
            json.append("\"weeklyPriceCap\": ").append(random.nextInt(1200) - 100);
            json.append(", \"maxRepeats\": ").append(random.nextInt(5) - 1);
            json.append(", \"preferFoodIds\": [");
            for (int k = 0; k < 6; k++) {
                json.append(k == 0 ? "" : ",").append(random.nextInt(40) - 2);
            }
            json.append("], \"avoidFoodIds\": [").append(random.nextInt(35)).append("]");
            json.append(", \"skipMeals\": [\"").append(meals[random.nextInt(meals.length)]).append("\",\"")
                    .append(meals[random.nextInt(meals.length)]).append("\"]");
            json.append(", \"x").append(i).append("\": true}");
            modelAnswers(json.toString(), "{\"summary\": \"Sushi Roll every day!\"}");

            final MealPlanTweakDto result = service.tweak(plan.id(), "surprise me " + i);
            assertEveryDishSafe(result.plan());
            assertFalse(result.summaryByAssistant(), json.toString());
            assertTrue(result.plan().maxRepeats() == 1 || result.plan().maxRepeats() == 2);
            assertTrue(result.plan().skipMeals().size() < 3);
            if (result.plan().weeklyPriceCap() != null) {
                assertTrue(result.plan().weeklyPriceCap() > 0);
            }
        }
    }

    @Test
    void aModelThatIsDownLeavesThePlanAloneAndOnlyTheTweakFails() {
        final MealPlanDto before = service.generate(MealPlanRequestDto.thisWeek());
        when(model.complete(anyList(), any())).thenThrow(new ChatUnavailableException("down"));

        assertThrows(ChatUnavailableException.class, () -> service.tweak(before.id(), "cheaper"));
        assertEquals(everyMeal(before), everyMeal(service.current(null)));
        service.swap(before.id(), THURSDAY, "LUNCH");
        service.generate(MealPlanRequestDto.thisWeek());
    }

    @Test
    void aSummaryModelThatFailsKeepsTheTemplate() {
        final MealPlanDto before = service.generate(MealPlanRequestDto.thisWeek());
        when(model.complete(anyList(), any())).thenReturn("{\"maxRepeats\": 1}")
                .thenThrow(new ChatUnavailableException("down"));

        final MealPlanTweakDto result = service.tweak(before.id(), "more variety");

        assertEquals(1, result.plan().maxRepeats());
        assertFalse(result.summaryByAssistant());
        assertTrue(result.plan().summary().startsWith("This week averages"));
    }

    @Test
    void aRequestThatChangesNothingLeavesTheWeekAlone() {
        final MealPlanDto before = service.generate(MealPlanRequestDto.thisWeek());
        modelAnswers("What a lovely day!", null);

        final MealPlanTweakDto result = service.tweak(before.id(), "hello");

        assertTrue(result.applied().isEmpty());
        assertFalse(result.ignored().isEmpty());
        assertEquals(everyMeal(before), everyMeal(result.plan()));
        verify(model, times(1)).complete(anyList(), any());
    }

    @Test
    void badRequestsNeverReachTheModel() {
        final MealPlanDto plan = service.generate(MealPlanRequestDto.thisWeek());

        assertThrows(IllegalArgumentException.class, () -> service.tweak(plan.id(), "   "));
        assertThrows(IllegalArgumentException.class, () -> service.tweak(plan.id(), "x".repeat(501)));
        signedIn = User.builder().id(8).username("alex").dietaryRestrictions("").build();
        assertThrows(ResourceNotFoundException.class, () -> service.tweak(plan.id(), "cheaper"));
        verify(model, never()).complete(anyList(), any());
    }
}
