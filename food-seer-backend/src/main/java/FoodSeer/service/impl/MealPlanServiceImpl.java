package FoodSeer.service.impl;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.TextStyle;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import FoodSeer.chat.ChatModelClient;
import FoodSeer.chat.ChatSafetyFilter;
import FoodSeer.constant.MealType;
import FoodSeer.dto.CalorieBudgetDto;
import FoodSeer.dto.MealPlanDto;
import FoodSeer.dto.MealPlanRequestDto;
import FoodSeer.dto.MealPlanTweakDto;
import FoodSeer.dto.NewOrderRequest;
import FoodSeer.dto.OrderDto;
import FoodSeer.entity.Food;
import FoodSeer.entity.MealPlan;
import FoodSeer.entity.MealPlanEntry;
import FoodSeer.entity.User;
import FoodSeer.exception.ChatUnavailableException;
import FoodSeer.exception.ResourceNotFoundException;
import FoodSeer.planner.Dish;
import FoodSeer.planner.MealSlot;
import FoodSeer.planner.PlanConstraints;
import FoodSeer.planner.PlanEvaluator;
import FoodSeer.planner.PlanSummary;
import FoodSeer.planner.PlanTweak;
import FoodSeer.planner.WeeklyPlanner;
import FoodSeer.repositories.FoodRepository;
import FoodSeer.repositories.MealPlanRepository;
import FoodSeer.service.CalorieBudgetService;
import FoodSeer.service.MealPlanService;
import FoodSeer.service.OrderService;
import FoodSeer.service.UserService;

/**
 * Stores weekly plans and runs the planner against the live menu and the
 * customer's saved allergies. Every dish is checked again here whenever a
 * plan is changed or ordered, so a menu edit after planning can never sneak an
 * unsafe dish into an order.
 */
@Service
public class MealPlanServiceImpl implements MealPlanService {

    /** Daily target when the customer has not set a calorie goal. */
    static final int DEFAULT_DAILY_TARGET = 2000;

    private final MealPlanRepository plans;
    private final FoodRepository foods;
    private final UserService users;
    private final CalorieBudgetService budgets;
    private final OrderService orders;
    private final ChatModelClient model;
    private final Clock clock;
    private final WeeklyPlanner planner = new WeeklyPlanner();

    /**
     * Spring constructor; uses the system clock.
     *
     * @param plans
     *            plan storage
     * @param foods
     *            the menu
     * @param users
     *            gives the signed-in customer
     * @param budgets
     *            calorie goal and meal logging
     * @param orders
     *            the normal order path
     * @param model
     *            reads plan changes typed in plain words
     */
    @Autowired
    public MealPlanServiceImpl(final MealPlanRepository plans, final FoodRepository foods, final UserService users,
            final CalorieBudgetService budgets, final OrderService orders, final ChatModelClient model) {
        this(plans, foods, users, budgets, orders, model, Clock.systemDefaultZone());
    }

    /**
     * Test constructor with a fixed clock.
     *
     * @param plans
     *            plan storage
     * @param foods
     *            the menu
     * @param users
     *            gives the signed-in customer
     * @param budgets
     *            calorie goal and meal logging
     * @param orders
     *            the normal order path
     * @param model
     *            reads plan changes typed in plain words
     * @param clock
     *            what "today" is
     */
    public MealPlanServiceImpl(final MealPlanRepository plans, final FoodRepository foods, final UserService users,
            final CalorieBudgetService budgets, final OrderService orders, final ChatModelClient model,
            final Clock clock) {
        this.plans = plans;
        this.foods = foods;
        this.users = users;
        this.budgets = budgets;
        this.orders = orders;
        this.model = model;
        this.clock = clock;
    }

    // Generate and read

    @Override
    @Transactional
    public MealPlanDto generate(final MealPlanRequestDto request) {
        final MealPlanRequestDto req = request == null ? MealPlanRequestDto.thisWeek() : request;
        final User user = customer();
        final LocalDate today = today();
        final LocalDate weekStart = weekOf(req.weekStart() == null ? today : req.weekStart());
        if (weekStart.plusDays(MealSlot.DAYS - 1).isBefore(today)) {
            throw new IllegalArgumentException("That week is over. Plan this week or a later one.");
        }
        final MealPlan existing = plans.findByUserAndWeekStart(user, weekStart).orElse(null);
        final PlanConstraints constraints = constraintsFor(req, existing, user);

        final Menu menu = menu(user);
        final MealPlan plan = existing != null ? existing : newPlan(user, weekStart);
        plan.setSeed(existing != null ? existing.getSeed() + 1 : Objects.hash(user.getId(), weekStart));
        store(plan, constraints);

        // Meals the customer committed to stay; everything else is planned again.
        final Map<MealSlot, List<MealPlanEntry>> kept = new LinkedHashMap<>();
        for (final Map.Entry<MealSlot, List<MealPlanEntry>> meal : bySlot(plan).entrySet()) {
            if (keep(meal.getKey(), meal.getValue(), constraints, menu, today)) {
                kept.put(meal.getKey(), meal.getValue());
            }
        }
        plan.getEntries().removeIf(e -> !kept.containsKey(slotOf(e)));

        final Map<MealSlot, List<Dish>> locked = new HashMap<>();
        kept.forEach((slot, entries) -> locked.put(slot, dishes(entries, menu)));
        final WeeklyPlanner.Result result = planner.plan(new WeeklyPlanner.Input(weekStart,
                menu.eligible(constraints), constraints, locked, plan.getSeed()));

        for (final Map.Entry<MealSlot, List<Dish>> meal : result.meals().entrySet()) {
            if (!kept.containsKey(meal.getKey())) {
                addEntries(plan, meal.getKey(), meal.getValue(), menu);
            }
        }
        plan.setSummary(PlanSummary.template(result.report(), PlanSummary.counts(result.meals().values())));
        return toDto(plans.save(plan), menu);
    }

    @Override
    @Transactional(readOnly = true)
    public MealPlanDto current(final LocalDate weekStart) {
        final User user = customer();
        final LocalDate start = weekOf(weekStart == null ? today() : weekStart);
        final MealPlan plan = plans.findByUserAndWeekStart(user, start)
                .orElseThrow(() -> new ResourceNotFoundException("No plan for this week yet."));
        return toDto(plan, menu(user));
    }

    // Change one meal

    @Override
    @Transactional
    public MealPlanDto swap(final Long planId, final LocalDate date, final String mealType) {
        final User user = customer();
        final MealPlan plan = owned(planId, user);
        final MealSlot slot = slotIn(plan, date, mealType);
        final List<MealPlanEntry> entries = entriesAt(plan, slot);
        requireChangeable(slot, entries);

        final Menu menu = menu(user);
        final PlanConstraints constraints = constraintsOf(plan);
        final List<Dish> picked = planner.swap(input(plan, menu, constraints), current(plan, menu), slot)
                .orElseThrow(() -> new IllegalStateException("Nothing else on the menu fits this meal."));
        plan.getEntries().removeAll(entries);
        addEntries(plan, slot, picked, menu);
        return toDto(plans.save(plan), menu);
    }

    @Override
    @Transactional
    public MealPlanDto lock(final Long planId, final LocalDate date, final String mealType, final boolean locked) {
        final User user = customer();
        final MealPlan plan = owned(planId, user);
        final MealSlot slot = slotIn(plan, date, mealType);
        final List<MealPlanEntry> entries = entriesAt(plan, slot);
        if (entries.isEmpty()) {
            throw new IllegalStateException("There is nothing planned for this meal.");
        }
        entries.forEach(e -> e.setLocked(locked));
        return toDto(plans.save(plan), menu(user));
    }

    @Override
    @Transactional
    public MealPlanDto move(final Long planId, final LocalDate date, final String mealType, final LocalDate toDate,
            final String toMealType) {
        final User user = customer();
        final MealPlan plan = owned(planId, user);
        final MealSlot from = slotIn(plan, date, mealType);
        final MealSlot to = slotIn(plan, toDate, toMealType);
        final List<MealPlanEntry> fromEntries = entriesAt(plan, from);
        final List<MealPlanEntry> toEntries = entriesAt(plan, to);
        requireChangeable(from, fromEntries);
        requireChangeable(to, toEntries);

        final Menu menu = menu(user);
        final PlanConstraints constraints = constraintsOf(plan);
        final List<String> problems = planner.moveProblems(input(plan, menu, constraints), current(plan, menu), from,
                to);
        if (!problems.isEmpty()) {
            throw new IllegalStateException(String.join(" ", problems));
        }
        for (final MealPlanEntry e : fromEntries) {
            e.setDate(to.date());
            e.setMealType(to.mealType());
        }
        for (final MealPlanEntry e : toEntries) {
            e.setDate(from.date());
            e.setMealType(from.mealType());
        }
        return toDto(plans.save(plan), menu);
    }

    // Order and eat

    @Override
    @Transactional
    public MealPlanDto orderMeal(final Long planId, final LocalDate date, final String mealType) {
        final User user = customer();
        final MealPlan plan = owned(planId, user);
        final MealSlot slot = slotIn(plan, date, mealType);
        final List<MealPlanEntry> entries = entriesAt(plan, slot);
        if (entries.isEmpty()) {
            throw new IllegalStateException("There is nothing planned for this meal.");
        }
        if (entries.stream().anyMatch(e -> e.getOrderId() != null)) {
            throw new IllegalStateException("This meal is already ordered.");
        }
        requireNotPast(slot.date());
        final Menu menu = menu(user);
        requireOrderable(entries, menu);

        final OrderDto order = orders.createOrder(NewOrderRequest.of("Meal plan: " + dayName(slot.date()) + " "
                + slot.mealType().toLowerCase(Locale.ROOT), foodIds(entries)));
        entries.forEach(e -> e.setOrderId(order.getId()));
        return toDto(plans.save(plan), menu);
    }

    @Override
    @Transactional
    public MealPlanDto orderDay(final Long planId, final LocalDate date) {
        final User user = customer();
        final MealPlan plan = owned(planId, user);
        requireInWeek(plan, date);
        requireNotPast(date);
        final List<MealPlanEntry> toOrder = new ArrayList<>();
        for (final String mealType : MealSlot.MEALS_IN_ORDER) {
            final List<MealPlanEntry> entries = entriesAt(plan, new MealSlot(date, mealType));
            if (!entries.isEmpty() && entries.stream().allMatch(e -> e.getOrderId() == null && !e.isEaten())) {
                toOrder.addAll(entries);
            }
        }
        if (toOrder.isEmpty()) {
            throw new IllegalStateException("Every meal that day is already ordered, eaten or empty.");
        }
        final Menu menu = menu(user);
        requireOrderable(toOrder, menu);

        final OrderDto order = orders.createOrder(NewOrderRequest.of("Meal plan: " + dayName(date), foodIds(toOrder)));
        toOrder.forEach(e -> e.setOrderId(order.getId()));
        return toDto(plans.save(plan), menu);
    }

    @Override
    @Transactional
    public MealPlanDto markEaten(final Long planId, final LocalDate date, final String mealType) {
        final User user = customer();
        final MealPlan plan = owned(planId, user);
        final MealSlot slot = slotIn(plan, date, mealType);
        if (!slot.date().equals(today())) {
            throw new IllegalStateException("You can only mark today's meals as eaten.");
        }
        final List<MealPlanEntry> entries = entriesAt(plan, slot);
        if (entries.isEmpty()) {
            throw new IllegalStateException("There is nothing planned for this meal.");
        }
        if (entries.stream().anyMatch(e -> !e.isEaten())) {
            // An ordered meal's calories already count toward today through the order.
            if (entries.stream().allMatch(e -> e.getOrderId() == null)) {
                budgets.logMeal(user, slot.mealType(), entries.stream().mapToInt(MealPlanEntry::getCalories).sum());
            }
            entries.forEach(e -> e.setEaten(true));
            plans.save(plan);
        }
        return toDto(plan, menu(user));
    }

    // Assistant

    @Override
    @Transactional
    public MealPlanTweakDto tweak(final Long planId, final String message) {
        final String text = message == null ? "" : message.trim();
        if (text.isEmpty()) {
            throw new IllegalArgumentException("Tell the assistant what to change.");
        }
        if (text.length() > PlanTweak.MAX_MESSAGE_LENGTH) {
            throw new IllegalArgumentException(
                    "Keep the request under " + PlanTweak.MAX_MESSAGE_LENGTH + " characters.");
        }
        final User user = customer();
        final MealPlan plan = owned(planId, user);
        final Menu menu = menu(user);
        final PlanConstraints current = constraintsOf(plan);
        // The model sees the dishes this customer can be planned, avoided ones included, and nothing else.
        final List<Dish> shown = menu.eligible(new PlanConstraints(current.dailyCalorieTarget(),
                current.weeklyPriceCap(), current.maxRepeats(), Set.of(), Set.of(), current.skipMeals()));

        // Throws ChatUnavailableException (503) before anything changes.
        final String raw = model.complete(PlanTweak.prompt(text, current, shown), PlanTweak.schema());
        final PlanTweak.Change change = PlanTweak.parse(raw, current, shown);
        if (!change.changesAnything()) {
            return new MealPlanTweakDto(toDto(plan, menu), change.applied(), change.ignored(), false);
        }

        generate(new MealPlanRequestDto(plan.getWeekStart(), null, change.weeklyPriceCap(), change.maxRepeats(),
                change.avoidFoodIds() == null ? null : List.copyOf(change.avoidFoodIds()),
                change.preferFoodIds() == null ? null : List.copyOf(change.preferFoodIds()),
                change.skipMeals() == null ? null : List.copyOf(change.skipMeals())));

        final Set<String> planned = plan.getEntries().stream().map(MealPlanEntry::getFoodName)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        final PlanTweak.SummaryRequest request = PlanTweak.summaryRequest(report(plan, menu), planned,
                change.applied());
        String summary = null;
        try {
            summary = PlanTweak.checkSummary(model.complete(request.prompt(), PlanTweak.summarySchema()), request,
                    menu.names());
        } catch (final ChatUnavailableException down) {
            // The plan already changed; the template summary from generate stays.
        }
        if (summary != null) {
            plan.setSummary(summary);
            plans.save(plan);
        }
        return new MealPlanTweakDto(toDto(plan, menu), change.applied(), change.ignored(), summary != null);
    }

    // Rules

    /**
     * Decides whether regenerating keeps a meal. Ordered or eaten meals always
     * stay. Earlier days stay as a record. A locked meal stays while every dish
     * is still on the menu and safe, and the customer still eats that meal.
     */
    private static boolean keep(final MealSlot slot, final List<MealPlanEntry> entries,
            final PlanConstraints constraints, final Menu menu, final LocalDate today) {
        if (entries.isEmpty()) {
            return false;
        }
        if (entries.stream().anyMatch(e -> e.getOrderId() != null || e.isEaten())) {
            return true;
        }
        if (constraints.skipMeals().contains(slot.mealType())) {
            return false;
        }
        if (slot.date().isBefore(today)) {
            return true;
        }
        return entries.stream().allMatch(MealPlanEntry::isLocked)
                && entries.stream().allMatch(e -> menu.problemWith(e) == null);
    }

    private void requireChangeable(final MealSlot slot, final List<MealPlanEntry> entries) {
        for (final MealPlanEntry e : entries) {
            if (e.getOrderId() != null) {
                throw new IllegalStateException("This meal is already ordered.");
            }
            if (e.isEaten()) {
                throw new IllegalStateException("This meal is already eaten.");
            }
            if (e.isLocked()) {
                throw new IllegalStateException("This meal is locked. Unlock it first.");
            }
        }
        requireNotPast(slot.date());
    }

    private void requireNotPast(final LocalDate date) {
        if (date.isBefore(today())) {
            throw new IllegalStateException("That day is already over.");
        }
    }

    private static void requireOrderable(final List<MealPlanEntry> entries, final Menu menu) {
        for (final MealPlanEntry e : entries) {
            final String problem = menu.problemWith(e);
            if (problem != null) {
                throw new IllegalStateException(problem + " Swap this meal before ordering.");
            }
        }
    }

    private static PlanConstraints constraintsFor(final MealPlanRequestDto req, final MealPlan existing,
            final User user, final int defaultTarget) {
        final int target = req.dailyCalorieTarget() != null ? req.dailyCalorieTarget()
                : existing != null ? existing.getDailyCalorieTarget() : defaultTarget;
        final Integer cap;
        if (req.weeklyPriceCap() != null) {
            cap = req.weeklyPriceCap() == 0 ? null : req.weeklyPriceCap();
        } else {
            cap = existing != null ? existing.getWeeklyPriceCap() : defaultWeeklyCap(user.getCostPreference());
        }
        final int maxRepeats = req.maxRepeats() != null ? req.maxRepeats()
                : existing != null ? existing.getMaxRepeats() : PlanConstraints.MAX_REPEATS;
        final Set<Long> avoid = req.avoidFoodIds() != null ? new LinkedHashSet<>(nonNull(req.avoidFoodIds()))
                : existing != null ? ids(existing.getAvoidFoodIds()) : Set.of();
        final Set<Long> prefer = req.preferFoodIds() != null ? new LinkedHashSet<>(nonNull(req.preferFoodIds()))
                : existing != null ? ids(existing.getPreferFoodIds()) : Set.of();
        final Set<String> skip = req.skipMeals() != null ? new LinkedHashSet<>(MealType.normalizeAll(req.skipMeals()))
                : existing != null ? meals(existing.getSkipMeals()) : Set.of();
        return new PlanConstraints(target, cap, maxRepeats, avoid, prefer, skip);
    }

    private PlanConstraints constraintsFor(final MealPlanRequestDto req, final MealPlan existing, final User user) {
        final boolean needDefault = req.dailyCalorieTarget() == null && existing == null;
        return constraintsFor(req, existing, user, needDefault ? defaultDailyTarget(user) : DEFAULT_DAILY_TARGET);
    }

    /**
     * @param user
     *            the customer
     * @return their saved daily calorie goal, kept inside what the planner
     *         accepts, or 2000 if they have none
     */
    private int defaultDailyTarget(final User user) {
        final CalorieBudgetDto budget = budgets.getBudgetFor(user);
        if (budget == null || !budget.goalSet() || budget.dailyCalorieGoal() == null) {
            return DEFAULT_DAILY_TARGET;
        }
        return Math.max(PlanConstraints.MIN_DAILY_TARGET,
                Math.min(PlanConstraints.MAX_DAILY_TARGET, budget.dailyCalorieGoal()));
    }

    /**
     * Turns the saved cost preference into a weekly cap: 21 meals at roughly the
     * per-dish limits the Recommendations page uses.
     *
     * @param costPreference
     *            "budget", "moderate", "premium", "no-limit" or null
     * @return dollars per week, or null for no cap
     */
    static Integer defaultWeeklyCap(final String costPreference) {
        if (costPreference == null) {
            return null;
        }
        switch (costPreference.trim().toLowerCase(Locale.ROOT)) {
            case "budget":
                return 350;
            case "moderate":
                return 500;
            case "premium":
                return 700;
            default:
                return null;
        }
    }

    // Plan storage helpers

    private static MealPlan newPlan(final User user, final LocalDate weekStart) {
        final MealPlan plan = new MealPlan();
        plan.setUser(user);
        plan.setWeekStart(weekStart);
        plan.setCreatedAt(LocalDateTime.now());
        return plan;
    }

    private static void store(final MealPlan plan, final PlanConstraints c) {
        plan.setDailyCalorieTarget(c.dailyCalorieTarget());
        plan.setWeeklyPriceCap(c.weeklyPriceCap());
        plan.setMaxRepeats(c.maxRepeats());
        plan.setAvoidFoodIds(joinIds(c.avoidFoodIds()));
        plan.setPreferFoodIds(joinIds(c.preferFoodIds()));
        plan.setSkipMeals(c.skipMeals().isEmpty() ? null
                : String.join(",", MealType.normalizeAll(c.skipMeals())));
    }

    /**
     * @param plan
     *            a stored plan
     * @return the rules it was planned with
     */
    static PlanConstraints constraintsOf(final MealPlan plan) {
        return new PlanConstraints(plan.getDailyCalorieTarget(), plan.getWeeklyPriceCap(), plan.getMaxRepeats(),
                ids(plan.getAvoidFoodIds()), ids(plan.getPreferFoodIds()), meals(plan.getSkipMeals()));
    }

    private static void addEntries(final MealPlan plan, final MealSlot slot, final List<Dish> dishes,
            final Menu menu) {
        int position = 0;
        for (final Dish dish : dishes) {
            final Food food = menu.byId.get(dish.id());
            if (food == null) {
                continue;
            }
            plan.addEntry(new MealPlanEntry(slot.date(), slot.mealType(), position++, food));
        }
    }

    private MealPlan owned(final Long planId, final User user) {
        return plans.findByIdAndUser(planId, user)
                .orElseThrow(() -> new ResourceNotFoundException("Meal plan not found: " + planId));
    }

    private static MealSlot slotIn(final MealPlan plan, final LocalDate date, final String mealType) {
        requireInWeek(plan, date);
        if (mealType == null || !MealType.isValid(mealType.trim().toUpperCase(Locale.ROOT))) {
            throw new IllegalArgumentException("Unknown meal type: " + mealType + ". Use BREAKFAST, LUNCH or DINNER.");
        }
        return new MealSlot(date, mealType);
    }

    private static void requireInWeek(final MealPlan plan, final LocalDate date) {
        if (date == null || date.isBefore(plan.getWeekStart())
                || !date.isBefore(plan.getWeekStart().plusDays(MealSlot.DAYS))) {
            throw new IllegalArgumentException("That day is not in this plan's week.");
        }
    }

    private static MealSlot slotOf(final MealPlanEntry e) {
        return new MealSlot(e.getDate(), e.getMealType());
    }

    private static List<MealPlanEntry> entriesAt(final MealPlan plan, final MealSlot slot) {
        final List<MealPlanEntry> list = new ArrayList<>();
        for (final MealPlanEntry e : plan.getEntries()) {
            if (slotOf(e).equals(slot)) {
                list.add(e);
            }
        }
        list.sort((a, b) -> Integer.compare(a.getPosition(), b.getPosition()));
        return list;
    }

    private static Map<MealSlot, List<MealPlanEntry>> bySlot(final MealPlan plan) {
        final Map<MealSlot, List<MealPlanEntry>> map = new LinkedHashMap<>();
        for (final MealSlot slot : MealSlot.week(plan.getWeekStart())) {
            map.put(slot, entriesAt(plan, slot));
        }
        return map;
    }

    private Map<MealSlot, List<Dish>> current(final MealPlan plan, final Menu menu) {
        final Map<MealSlot, List<Dish>> map = new HashMap<>();
        bySlot(plan).forEach((slot, entries) -> map.put(slot, dishes(entries, menu)));
        return map;
    }

    private static WeeklyPlanner.Input input(final MealPlan plan, final Menu menu, final PlanConstraints c) {
        return new WeeklyPlanner.Input(plan.getWeekStart(), menu.eligible(c), c, Map.of(), plan.getSeed());
    }

    /** A planned meal as the planner sees it: the planned calories and price, the menu's tags. */
    private static List<Dish> dishes(final List<MealPlanEntry> entries, final Menu menu) {
        final List<Dish> list = new ArrayList<>();
        for (final MealPlanEntry e : entries) {
            final Food food = menu.byId.get(e.getFoodId());
            list.add(new Dish(e.getFoodId(), e.getFoodName(), e.getCalories(), e.getPrice(),
                    food == null || food.getRating() == null ? 0.0 : food.getRating(),
                    food == null || food.getMealTypes() == null ? Set.of() : Set.copyOf(food.getMealTypes()),
                    food == null || food.getAllergies() == null ? List.of() : List.copyOf(food.getAllergies())));
        }
        return list;
    }

    // Output

    /** Calories per day, cost and warnings for the plan as stored now. */
    private static PlanEvaluator.Report report(final MealPlan plan, final Menu menu) {
        final PlanConstraints c = constraintsOf(plan);
        final List<PlanEvaluator.Meal> meals = new ArrayList<>();
        bySlot(plan).forEach((slot, entries) -> meals.add(new PlanEvaluator.Meal(slot,
                entries.stream().mapToInt(MealPlanEntry::getCalories).sum(),
                entries.stream().mapToInt(MealPlanEntry::getPrice).sum(), entries.size(),
                c.skipMeals().contains(slot.mealType()))));
        return PlanEvaluator.evaluate(meals, c.dailyCalorieTarget(), c.weeklyPriceCap(), menu.eligible(c).size());
    }

    private MealPlanDto toDto(final MealPlan plan, final Menu menu) {
        final PlanConstraints c = constraintsOf(plan);
        final Map<MealSlot, List<MealPlanEntry>> slots = bySlot(plan);
        final PlanEvaluator.Report report = report(plan, menu);

        final List<MealPlanDto.Day> days = new ArrayList<>();
        for (final PlanEvaluator.DayReport day : report.days()) {
            final List<String> warnings = new ArrayList<>(day.warnings());
            final List<MealPlanDto.Meal> dayMeals = new ArrayList<>();
            for (final String mealType : MealSlot.MEALS_IN_ORDER) {
                final List<MealPlanEntry> entries = slots.get(new MealSlot(day.date(), mealType));
                final boolean ordered = entries.stream().anyMatch(e -> e.getOrderId() != null);
                final boolean eaten = !entries.isEmpty() && entries.stream().allMatch(MealPlanEntry::isEaten);
                final List<MealPlanDto.Dish> dishes = new ArrayList<>();
                for (final MealPlanEntry e : entries) {
                    final Food food = menu.byId.get(e.getFoodId());
                    dishes.add(new MealPlanDto.Dish(e.getFoodId(), e.getFoodName(), e.getCalories(), e.getPrice(),
                            food == null || food.getAllergies() == null ? List.of()
                                    : List.copyOf(food.getAllergies())));
                    final String problem = ordered || eaten ? null : menu.problemWith(e);
                    if (problem != null) {
                        warnings.add(problem);
                    }
                }
                dayMeals.add(new MealPlanDto.Meal(mealType, c.skipMeals().contains(mealType),
                        !entries.isEmpty() && entries.stream().allMatch(MealPlanEntry::isLocked), eaten,
                        entries.stream().map(MealPlanEntry::getOrderId).filter(Objects::nonNull).findFirst()
                                .orElse(null),
                        entries.stream().mapToInt(MealPlanEntry::getCalories).sum(),
                        entries.stream().mapToInt(MealPlanEntry::getPrice).sum(), dishes));
            }
            days.add(new MealPlanDto.Day(day.date(), day.calories(), day.target(), day.status().name(),
                    List.copyOf(warnings), dayMeals));
        }
        return new MealPlanDto(plan.getId(), plan.getWeekStart(), c.dailyCalorieTarget(), c.weeklyPriceCap(),
                c.maxRepeats(), List.copyOf(c.avoidFoodIds()), List.copyOf(c.preferFoodIds()),
                MealType.normalizeAll(c.skipMeals()), plan.getSummary(), report.weeklyCost(), report.warnings(), days);
    }

    // Small helpers

    private User customer() {
        final User user = users.getCurrentUser();
        if (user == null) {
            throw new IllegalStateException("No authenticated user found");
        }
        return user;
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    /**
     * @param day
     *            any day
     * @return the Monday of its week
     */
    static LocalDate weekOf(final LocalDate day) {
        return day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    private static String dayName(final LocalDate date) {
        return date.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.US) + " " + date;
    }

    private static List<Long> foodIds(final List<MealPlanEntry> entries) {
        return entries.stream().map(MealPlanEntry::getFoodId).collect(Collectors.toList());
    }

    private static <T> List<T> nonNull(final Collection<T> values) {
        return values.stream().filter(Objects::nonNull).collect(Collectors.toList());
    }

    private static String joinIds(final Set<Long> ids) {
        return ids.isEmpty() ? null : ids.stream().sorted().map(String::valueOf).collect(Collectors.joining(","));
    }

    private static Set<Long> ids(final String text) {
        if (text == null || text.isBlank()) {
            return Set.of();
        }
        final Set<Long> ids = new LinkedHashSet<>();
        for (final String part : text.split(",")) {
            try {
                ids.add(Long.parseLong(part.trim()));
            } catch (final NumberFormatException ignored) {
                // A hand-edited row; skip the bad id rather than fail the plan.
            }
        }
        return ids;
    }

    private static Set<String> meals(final String text) {
        if (text == null || text.isBlank()) {
            return Set.of();
        }
        return new LinkedHashSet<>(MealType.normalizeAll(Arrays.asList(text.split(","))));
    }

    private Menu menu(final User user) {
        return new Menu(foods.findByActiveTrue(), user.getDietaryRestrictions());
    }

    /** The active menu, read once per request, and the customer's restrictions. */
    private static final class Menu {
        private final String restrictions;
        private final Map<Long, Food> byId = new HashMap<>();

        Menu(final List<Food> foods, final String restrictions) {
            this.restrictions = restrictions;
            for (final Food food : foods == null ? List.<Food> of() : foods) {
                if (food != null && food.getId() != null && food.isActive()) {
                    byId.put(food.getId(), food);
                }
            }
        }

        List<String> names() {
            return byId.values().stream().map(Food::getFoodName).filter(Objects::nonNull)
                    .collect(Collectors.toList());
        }

        List<Dish> eligible(final PlanConstraints c) {
            return WeeklyPlanner.eligibleDishes(byId.values(), restrictions, c, Dish::of);
        }

        /**
         * @return why a planned dish can't be served to this customer now, or
         *         null if it can
         */
        String problemWith(final MealPlanEntry e) {
            final Food food = byId.get(e.getFoodId());
            if (food == null) {
                return PlanSummary.titleCase(e.getFoodName()) + " is no longer on the menu.";
            }
            if (!ChatSafetyFilter.isSafeFor(food, restrictions)) {
                return PlanSummary.titleCase(e.getFoodName()) + " is not safe for your allergies.";
            }
            return null;
        }
    }
}
