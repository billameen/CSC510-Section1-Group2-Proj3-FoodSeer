package FoodSeer.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import FoodSeer.dto.CalorieBudgetDto;
import FoodSeer.dto.FitnessData;
import FoodSeer.dto.FoodRecommendationDto;
import FoodSeer.entity.Food;
import FoodSeer.entity.MealLog;
import FoodSeer.entity.Order;
import FoodSeer.entity.User;
import FoodSeer.repositories.FoodRepository;
import FoodSeer.repositories.MealLogRepository;
import FoodSeer.repositories.OrderRepository;
import FoodSeer.service.impl.CalorieBudgetServiceImpl;

/**
 * Unit tests for {@link CalorieBudgetServiceImpl}, the core service behind
 * the Fitness-Based Calorie Tracking use case.
 *
 * <p>All four of the service's collaborators ({@link FitnessDataService},
 * {@link FoodRepository}, {@link OrderRepository}, {@link MealLogRepository})
 * are mocked, so these tests exercise the budget-computation, meal-logging,
 * and recommendation-filtering logic in isolation, with no real database or
 * filesystem involved.
 *
 * <p>Covers three behaviors of the service:
 * <ul>
 *   <li>{@code getBudgetFor} - computing goal + burned - consumed, and all
 *       the "not tracked" / "not set" edge cases around it</li>
 *   <li>{@code logMeal} - validating and upserting a meal-log entry</li>
 *   <li>{@code getRecommendedFoodsFor} - filtering the menu by remaining
 *       budget, and falling back to the full menu when the budget can't be
 *       computed</li>
 * </ul>
 */
@ExtendWith(MockitoExtension.class)
class CalorieBudgetServiceImplTest {

    @Mock
    private FitnessDataService fitnessDataService;

    @Mock
    private FoodRepository foodRepository;

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private MealLogRepository mealLogRepository;

    @InjectMocks
    private CalorieBudgetServiceImpl calorieBudgetService;

    /**
     * Builds a bare {@link User} with just a username set - enough for the
     * service under test, which only reads username, dailyCalorieGoal, and
     * identity (for equals/hashCode-based mock matching).
     *
     * @param username the username to assign
     * @return a new, unsaved User instance
     */
    private User user(final String username) {
        final User u = new User();
        u.setUsername(username);
        return u;
    }

    // --- getBudgetFor ---

    /**
     * A null user (e.g. an unauthenticated caller slipping through) must not
     * throw - every field in the returned budget should report the "nothing
     * known" state rather than guessing at defaults.
     */
    @Test
    void getBudgetFor_nullUser_returnsAllDefaults() {
        final CalorieBudgetDto budget = calorieBudgetService.getBudgetFor(null);

        assertNull(budget.caloriesBurnedToday());
        assertFalse(budget.fitnessDataTracked());
        assertNull(budget.dailyCalorieGoal());
        assertFalse(budget.goalSet());
        assertEquals(0, budget.caloriesConsumedToday());
        assertTrue(budget.loggedMealsToday().isEmpty());
        assertNull(budget.remainingCalories());
    }

    /**
     * A user with no fitness file and no saved goal should get
     * fitnessDataTracked=false, goalSet=false, and a null remainingCalories -
     * never a guessed or zero-defaulted number.
     */
    @Test
    void getBudgetFor_noFitnessFile_noGoal_remainingIsNull() {
        final User u = user("nodata_user");
        when(fitnessDataService.getTodaysFitnessData("nodata_user")).thenReturn(Optional.empty());
        when(orderRepository.findByUser(u)).thenReturn(List.of());
        when(mealLogRepository.findByUserAndLogDate(eq(u), any(LocalDate.class))).thenReturn(List.of());

        final CalorieBudgetDto budget = calorieBudgetService.getBudgetFor(u);

        assertFalse(budget.fitnessDataTracked());
        assertNull(budget.caloriesBurnedToday());
        assertFalse(budget.goalSet());
        assertNull(budget.remainingCalories());
    }

    /**
     * The core happy-path formula: with fitness data tracked and a goal set,
     * remaining calories = goal + burned - consumed (zero consumed here).
     */
    @Test
    void getBudgetFor_fitnessTracked_andGoalSet_computesRemaining() {
        final User u = user("tracked_user");
        u.setDailyCalorieGoal(1800);
        when(fitnessDataService.getTodaysFitnessData("tracked_user"))
                .thenReturn(Optional.of(new FitnessData("tracked_user", "2026-10-14", 300, 5000, 40)));
        when(orderRepository.findByUser(u)).thenReturn(List.of());
        when(mealLogRepository.findByUserAndLogDate(eq(u), any(LocalDate.class))).thenReturn(List.of());

        final CalorieBudgetDto budget = calorieBudgetService.getBudgetFor(u);

        assertTrue(budget.fitnessDataTracked());
        assertEquals(300, budget.caloriesBurnedToday());
        assertTrue(budget.goalSet());
        assertEquals(0, budget.caloriesConsumedToday());
        // 1800 goal + 300 burned - 0 consumed
        assertEquals(2100, budget.remainingCalories());
    }

    /**
     * Consumed calories must combine both sources: calories from today's
     * FoodSeer orders, and calories from manually logged meals, summed
     * together into one caloriesConsumedToday total.
     */
    @Test
    void getBudgetFor_subtractsTodaysOrders_andLoggedMeals() {
        final User u = user("full_user");
        u.setDailyCalorieGoal(2000);
        when(fitnessDataService.getTodaysFitnessData("full_user"))
                .thenReturn(Optional.of(new FitnessData("full_user", "2026-10-14", 200, 4000, 30)));

        final Food food = new Food("BURGER", 5, 10, List.of());
        food.setCalories(600);
        final Order todaysOrder = new Order(1L, "lunch order");
        todaysOrder.setFoods(List.of(food));
        todaysOrder.setCreatedAt(LocalDateTime.now());
        when(orderRepository.findByUser(u)).thenReturn(List.of(todaysOrder));

        final MealLog loggedBreakfast = new MealLog();
        loggedBreakfast.setMealType("BREAKFAST");
        loggedBreakfast.setCalories(400);
        when(mealLogRepository.findByUserAndLogDate(eq(u), any(LocalDate.class))).thenReturn(List.of(loggedBreakfast));

        final CalorieBudgetDto budget = calorieBudgetService.getBudgetFor(u);

        // 600 from the order + 400 from the logged meal
        assertEquals(1000, budget.caloriesConsumedToday());
        assertEquals(1, budget.loggedMealsToday().size());
        assertEquals("BREAKFAST", budget.loggedMealsToday().get(0).mealType());
        // 2000 goal + 200 burned - 1000 consumed
        assertEquals(1200, budget.remainingCalories());
    }

    /** A cancelled order was never eaten, so it doesn't count toward today or the history. */
    @Test
    void cancelledOrdersDontCountTowardCalories() {
        final User u = user("cancel_user");
        u.setDailyCalorieGoal(2000);
        when(fitnessDataService.getTodaysFitnessData("cancel_user"))
                .thenReturn(Optional.of(new FitnessData("cancel_user", "2026-10-14", 0, 0, 0)));
        final Food food = new Food("BURGER", 5, 10, List.of());
        food.setCalories(600);
        final Order cancelled = new Order(5L, "changed my mind");
        cancelled.setFoods(List.of(food));
        cancelled.setCreatedAt(LocalDateTime.now());
        cancelled.setStatus(FoodSeer.constant.OrderStatus.CANCELLED);
        when(orderRepository.findByUser(u)).thenReturn(List.of(cancelled));

        assertEquals(0, calorieBudgetService.getBudgetFor(u).caloriesConsumedToday());
        assertTrue(calorieBudgetService.getConsumptionHistory(u).stream()
                .allMatch(day -> day.caloriesConsumed() == 0));
    }

    /**
     * Only orders placed today should count toward today's consumption - an
     * order from yesterday, even with real calorie data, must be excluded.
     */
    @Test
    void getBudgetFor_ignoresOrdersFromOtherDays() {
        final User u = user("yesterday_user");
        u.setDailyCalorieGoal(2000);
        when(fitnessDataService.getTodaysFitnessData("yesterday_user"))
                .thenReturn(Optional.of(new FitnessData("yesterday_user", "2026-10-14", 0, 0, 0)));

        final Food food = new Food("PIZZA", 5, 10, List.of());
        food.setCalories(800);
        final Order yesterdaysOrder = new Order(2L, "yesterday order");
        yesterdaysOrder.setFoods(List.of(food));
        yesterdaysOrder.setCreatedAt(LocalDateTime.now().minusDays(1));
        when(orderRepository.findByUser(u)).thenReturn(List.of(yesterdaysOrder));
        when(mealLogRepository.findByUserAndLogDate(eq(u), any(LocalDate.class))).thenReturn(List.of());

        final CalorieBudgetDto budget = calorieBudgetService.getBudgetFor(u);

        // yesterday's order must not count toward today's consumption
        assertEquals(0, budget.caloriesConsumedToday());
    }

    /**
     * A food with no recorded calorie value must contribute nothing to the
     * consumed total - it is excluded from the sum, not silently treated as
     * zero calories (which would be indistinguishable from "verified free").
     */
    @Test
    void getBudgetFor_foodsWithNoCalories_areNotCountedAsZero() {
        final User u = user("missing_calorie_user");
        u.setDailyCalorieGoal(2000);
        when(fitnessDataService.getTodaysFitnessData("missing_calorie_user"))
                .thenReturn(Optional.of(new FitnessData("missing_calorie_user", "2026-10-14", 100, 0, 0)));

        // a food with no calories recorded at all
        final Food untaggedFood = new Food("MYSTERY", 1, 5, List.of());
        final Order order = new Order(3L, "order");
        order.setFoods(List.of(untaggedFood));
        order.setCreatedAt(LocalDateTime.now());
        when(orderRepository.findByUser(u)).thenReturn(List.of(order));
        when(mealLogRepository.findByUserAndLogDate(eq(u), any(LocalDate.class))).thenReturn(List.of());

        final CalorieBudgetDto budget = calorieBudgetService.getBudgetFor(u);

        // the untagged food contributes nothing, not zero-by-coincidence but by design
        assertEquals(0, budget.caloriesConsumedToday());
    }

    // --- logMeal ---

    /** Logging a meal with no authenticated user must fail loudly, not silently no-op. */
    @Test
    void logMeal_nullUser_throws() {
        assertThrows(IllegalArgumentException.class, () -> calorieBudgetService.logMeal(null, "BREAKFAST", 300));
    }

    /**
     * Only BREAKFAST/LUNCH/DINNER are recognized meal types; anything else
     * must be rejected, and the error message should name the bad value to
     * help the caller debug it.
     */
    @Test
    void logMeal_invalidMealType_throws() {
        final User u = user("someone");
        final IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> calorieBudgetService.logMeal(u, "BRUNCH", 300));
        assertTrue(ex.getMessage().contains("BRUNCH"));
    }

    /** A negative calorie count makes no physical sense and must be rejected. */
    @Test
    void logMeal_negativeCalories_throws() {
        final User u = user("someone");
        assertThrows(IllegalArgumentException.class, () -> calorieBudgetService.logMeal(u, "LUNCH", -1));
    }

    /**
     * Logging a meal for the first time today should create and save a new
     * {@link MealLog} row, with the meal type normalized to uppercase
     * regardless of how the caller cased it ("dinner" -> "DINNER").
     */
    @Test
    void logMeal_newEntry_isSavedWithNormalizedMealType() {
        final User u = user("logger");
        when(mealLogRepository.findByUserAndLogDateAndMealType(eq(u), any(LocalDate.class), eq("DINNER")))
                .thenReturn(Optional.empty());
        when(fitnessDataService.getTodaysFitnessData("logger")).thenReturn(Optional.empty());
        when(orderRepository.findByUser(u)).thenReturn(List.of());
        when(mealLogRepository.findByUserAndLogDate(eq(u), any(LocalDate.class))).thenReturn(List.of());

        calorieBudgetService.logMeal(u, "dinner", 700);

        final ArgumentCaptor<MealLog> captor = ArgumentCaptor.forClass(MealLog.class);
        verify(mealLogRepository).save(captor.capture());
        final MealLog saved = captor.getValue();
        assertEquals("DINNER", saved.getMealType());
        assertEquals(700, saved.getCalories());
        assertEquals(u, saved.getUser());
        assertEquals(LocalDate.now(ZoneId.systemDefault()), saved.getLogDate());
    }

    /**
     * Re-logging the same meal slot on the same day (e.g. correcting an
     * earlier entry) must update the existing row in place - verified here
     * by checking the saved entity keeps the original row's id.
     */
    @Test
    void logMeal_existingEntry_isUpdatedNotDuplicated() {
        final User u = user("relogger");
        final MealLog existing = new MealLog();
        existing.setId(99L);
        existing.setUser(u);
        existing.setMealType("LUNCH");
        existing.setCalories(500);
        when(mealLogRepository.findByUserAndLogDateAndMealType(eq(u), any(LocalDate.class), eq("LUNCH")))
                .thenReturn(Optional.of(existing));
        when(fitnessDataService.getTodaysFitnessData("relogger")).thenReturn(Optional.empty());
        when(orderRepository.findByUser(u)).thenReturn(List.of());
        when(mealLogRepository.findByUserAndLogDate(eq(u), any(LocalDate.class))).thenReturn(List.of());

        calorieBudgetService.logMeal(u, "LUNCH", 650);

        final ArgumentCaptor<MealLog> captor = ArgumentCaptor.forClass(MealLog.class);
        verify(mealLogRepository).save(captor.capture());
        // the same row (same id) was updated, not a new one created
        assertEquals(99L, captor.getValue().getId());
        assertEquals(650, captor.getValue().getCalories());
    }

    // --- getRecommendedFoodsFor ---

    /**
     * When the budget can't be computed (no goal, or fitness not tracked),
     * the recommendation must fall back to the full, unfiltered menu rather
     * than guessing or returning an empty list.
     */
    @Test
    void getRecommendedFoodsFor_budgetNotComputable_returnsFullMenu() {
        final User u = user("no_budget_user");
        when(fitnessDataService.getTodaysFitnessData("no_budget_user")).thenReturn(Optional.empty());
        when(orderRepository.findByUser(u)).thenReturn(List.of());
        when(mealLogRepository.findByUserAndLogDate(eq(u), any(LocalDate.class))).thenReturn(List.of());

        final Food a = new Food("A", 1, 1, List.of());
        a.setCalories(100);
        final Food b = new Food("B", 1, 1, List.of());
        when(foodRepository.findByActiveTrue()).thenReturn(List.of(a, b));

        final FoodRecommendationDto result = calorieBudgetService.getRecommendedFoodsFor(u);

        assertFalse(result.budgetApplied());
        assertEquals(2, result.foods().size());
        assertEquals(0, result.excludedForMissingCalories());
        assertEquals(0, result.excludedForAllergens());
    }

    /**
     * With a real, computable budget, the recommendation must include only
     * foods at or under the remaining calories, exclude foods over budget,
     * and separately count (not silently drop) foods with no calorie value.
     */
    @Test
    void getRecommendedFoodsFor_filtersAndCountsExclusions() {
        final User u = user("budget_user");
        u.setDailyCalorieGoal(500);
        when(fitnessDataService.getTodaysFitnessData("budget_user"))
                .thenReturn(Optional.of(new FitnessData("budget_user", "2026-10-14", 0, 0, 0)));
        when(orderRepository.findByUser(u)).thenReturn(List.of());
        when(mealLogRepository.findByUserAndLogDate(eq(u), any(LocalDate.class))).thenReturn(List.of());

        // remaining budget = 500 + 0 - 0 = 500
        final Food fits = new Food("SALAD", 1, 1, List.of());
        fits.setCalories(300);
        final Food tooMany = new Food("FEAST", 1, 1, List.of());
        tooMany.setCalories(900);
        final Food untagged = new Food("MYSTERY", 1, 1, List.of());
        when(foodRepository.findByActiveTrue()).thenReturn(List.of(fits, tooMany, untagged));

        final FoodRecommendationDto result = calorieBudgetService.getRecommendedFoodsFor(u);

        assertTrue(result.budgetApplied());
        assertEquals(1, result.foods().size());
        assertEquals("SALAD", result.foods().get(0).getFoodName());
        assertEquals(1, result.excludedForMissingCalories());
    }

    /**
     * Milestone 1b (#19): the customer's saved allergies are applied on the
     * server, with the same matcher as the safe menu, so plurals and groups
     * count ("nuts" hides a PEANUTS dish).
     */
    @Test
    void getRecommendedFoodsFor_dropsDishesThatMatchTheSavedAllergies() {
        final User u = budgetOf500("nut_user");
        u.setDietaryRestrictions("nuts");

        final Food salad = new Food("SALAD", 1, 1, List.of());
        salad.setCalories(300);
        final Food granola = new Food("GRANOLA BAR", 1, 1, List.of("PEANUTS"));
        granola.setCalories(200);
        when(foodRepository.findByActiveTrue()).thenReturn(List.of(salad, granola));

        final FoodRecommendationDto result = calorieBudgetService.getRecommendedFoodsFor(u);

        assertEquals(List.of("SALAD"), result.foods().stream().map(f -> f.getFoodName()).toList());
        assertEquals(1, result.excludedForAllergens());
    }

    /** Allergies still apply when there is no budget to filter by. */
    @Test
    void getRecommendedFoodsFor_budgetNotComputable_stillDropsUnsafeDishes() {
        final User u = user("vegan_no_goal");
        u.setDietaryRestrictions("vegan");
        when(fitnessDataService.getTodaysFitnessData("vegan_no_goal")).thenReturn(Optional.empty());
        when(orderRepository.findByUser(u)).thenReturn(List.of());
        when(mealLogRepository.findByUserAndLogDate(eq(u), any(LocalDate.class))).thenReturn(List.of());

        final Food tofu = new Food("TOFU BOWL", 1, 1, List.of("SOY"));
        final Food omelet = new Food("OMELET", 1, 1, List.of("EGGS", "MILK"));
        final Food burger = new Food("BURGER", 1, 1, List.of("MEAT", "BEEF"));
        when(foodRepository.findByActiveTrue()).thenReturn(List.of(tofu, omelet, burger));

        final FoodRecommendationDto result = calorieBudgetService.getRecommendedFoodsFor(u);

        assertFalse(result.budgetApplied());
        assertEquals(List.of("TOFU BOWL"), result.foods().stream().map(f -> f.getFoodName()).toList());
        assertEquals(2, result.excludedForAllergens());
    }

    /**
     * A dish that is unsafe and has no calorie value is counted once, as an
     * allergen, so the page's two counts never double up.
     */
    @Test
    void getRecommendedFoodsFor_anUnsafeDishWithNoCaloriesIsCountedOnceAsAnAllergen() {
        final User u = budgetOf500("milk_user");
        u.setDietaryRestrictions("lactose intolerant");

        final Food milkshake = new Food("MILKSHAKE", 1, 1, List.of("MILK"));
        final Food mystery = new Food("MYSTERY", 1, 1, List.of());
        when(foodRepository.findByActiveTrue()).thenReturn(List.of(milkshake, mystery));

        final FoodRecommendationDto result = calorieBudgetService.getRecommendedFoodsFor(u);

        assertEquals(1, result.excludedForAllergens());
        assertEquals(1, result.excludedForMissingCalories());
        assertTrue(result.foods().isEmpty());
    }

    /** A user with a goal of 500, nothing burned and nothing eaten: 500 calories remain. */
    private User budgetOf500(final String username) {
        final User u = user(username);
        u.setDailyCalorieGoal(500);
        when(fitnessDataService.getTodaysFitnessData(username))
                .thenReturn(Optional.of(new FitnessData(username, "2026-10-14", 0, 0, 0)));
        when(orderRepository.findByUser(u)).thenReturn(List.of());
        when(mealLogRepository.findByUserAndLogDate(eq(u), any(LocalDate.class))).thenReturn(List.of());
        return u;
    }

    /**
     * When logMeal's validation fails, nothing should be persisted - this
     * guards against a save call sneaking in before the validation checks.
     */
    @Test
    void logMeal_doesNotSaveWhenValidationFails() {
        final User u = user("invalid_logger");
        assertThrows(IllegalArgumentException.class, () -> calorieBudgetService.logMeal(u, "SECOND_BREAKFAST", 100));
        verify(mealLogRepository, never()).save(any());
    }

    /**
     * {@code getConsumptionHistory} should sum each day's orders and logged
     * meals together under that day's date, and list the most recent day
     * first - this is the data the calorie-history page renders.
     */
    @Test
    void getConsumptionHistory_aggregatesOrdersAndMealLogsByDateMostRecentFirst() {
        // the test user whose history we're computing
        final User u = user("history_user");

        // a food with a known calorie value, for today's order
        final Food pizza = new Food("PIZZA", 5, 10, List.of());
        // the calorie value the test asserts against later
        pizza.setCalories(800);
        // an order placed today
        final Order todayOrder = new Order(10L, "today order");
        // this order contains just the pizza
        todayOrder.setFoods(List.of(pizza));
        // stamp it as created right now, so it falls on "today"
        todayOrder.setCreatedAt(LocalDateTime.now());

        // a food with a known calorie value, for yesterday's order
        final Food salad = new Food("SALAD", 5, 10, List.of());
        // the calorie value the test asserts against later
        salad.setCalories(300);
        // an order placed yesterday
        final Order yesterdayOrder = new Order(11L, "yesterday order");
        // this order contains just the salad
        yesterdayOrder.setFoods(List.of(salad));
        // stamp it as created exactly one day ago, so it falls on "yesterday"
        yesterdayOrder.setCreatedAt(LocalDateTime.now().minusDays(1));

        // the service looks up every order the user has ever placed, regardless of date
        when(orderRepository.findByUser(u)).thenReturn(List.of(todayOrder, yesterdayOrder));

        // a logged meal on the same "yesterday" date, which should add onto that day's order total
        final MealLog yesterdayMeal = new MealLog();
        // which user this logged meal belongs to
        yesterdayMeal.setUser(u);
        // the calendar day this entry is for: exactly one day ago, matching yesterdayOrder
        yesterdayMeal.setLogDate(LocalDate.now(ZoneId.systemDefault()).minusDays(1));
        // which meal slot this entry represents
        yesterdayMeal.setMealType("DINNER");
        // the calorie value the test asserts against later
        yesterdayMeal.setCalories(200);
        // the service looks up every logged meal the user has, regardless of date
        when(mealLogRepository.findByUser(u)).thenReturn(List.of(yesterdayMeal));

        // call the method under test
        final List<FoodSeer.dto.DailyCalorieHistoryDto> history = calorieBudgetService.getConsumptionHistory(u);

        // exactly two distinct days should be reported: today and yesterday
        assertEquals(2, history.size());
        // most recent day first
        assertEquals(LocalDate.now(ZoneId.systemDefault()), history.get(0).date());
        // today's total is just the pizza order (no logged meals today)
        assertEquals(800, history.get(0).caloriesConsumed());
        // the second row should be yesterday's date
        assertEquals(LocalDate.now(ZoneId.systemDefault()).minusDays(1), history.get(1).date());
        // yesterday's order (300) plus yesterday's logged meal (200)
        assertEquals(500, history.get(1).caloriesConsumed());
    }

    /**
     * No authenticated user means there is nothing to report - the method
     * should degrade to an empty list rather than throwing.
     */
    @Test
    void getConsumptionHistory_returnsEmptyListForNullUser() {
        // a null user must yield an empty list, never a thrown exception
        assertTrue(calorieBudgetService.getConsumptionHistory(null).isEmpty());
    }
}
