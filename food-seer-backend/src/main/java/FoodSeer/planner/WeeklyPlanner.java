package FoodSeer.planner;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;

import FoodSeer.chat.ChatSafetyFilter;
import FoodSeer.constant.MealType;
import FoodSeer.entity.Food;

/**
 * Plans a week of breakfasts, lunches and dinners from the menu.
 *
 * <p>
 * <b>Hard rules</b>, never broken: only active, in-stock dishes with known
 * calories that are safe for the customer's restrictions (the same
 * {@link ChatSafetyFilter#isSafeFor} check the assistant uses); a dish only in
 * the meals its tags allow; never an avoided dish; a dish at most
 * {@code maxRepeats} times a week and never in two meals in a row; the week
 * within the price cap.
 * </p>
 *
 * <p>
 * <b>Goals</b>, met as well as the menu allows: each day within 10% of the
 * calorie target, meals balanced across the day (breakfast 25%, lunch 35%,
 * dinner 40%), higher-rated and preferred dishes, and as few dishes per meal
 * as needed.
 * </p>
 *
 * <p>
 * <b>Search.</b> Each meal is 1 to 3 different dishes. A greedy pass fills the
 * meals in time order, keeping enough budget for the meals still to come; then
 * local search re-picks one meal at a time while that lowers the cost, until
 * nothing improves. With a price cap, the search may overspend at a cost per
 * dollar while it looks, so money can move from one day to another; a repair
 * step then cuts the cheapest calories per dollar until the week is under the
 * cap, and a last pass polishes with the cap as a hard rule. It tries a few
 * overspending costs and keeps the plan closest to the calorie targets. The
 * seed fixes the order dishes are tried in, so the same inputs always give the
 * same plan.
 * </p>
 */
public final class WeeklyPlanner {

    /** A day is on target within this share of the daily target. */
    public static final double WINDOW = 0.10;

    /** Most dishes in one meal (a main, a side and a drink). */
    public static final int MAX_DISHES_PER_MEAL = 3;

    /** Most dishes considered for one meal type, to keep the search fast on a large menu. */
    static final int MAX_DISHES_PER_MEAL_TYPE = 60;

    /** Share of the daily target each meal aims for. */
    static final Map<String, Double> SHARE = Map.of(MealType.BREAKFAST, 0.25, MealType.LUNCH, 0.35, MealType.DINNER,
            0.40);

    /** Local search stops after this many passes even if it is still improving. */
    static final int MAX_PASSES = 60;

    /** Pair moves stop after this many passes even if they still improve. */
    static final int MAX_PAIR_PASSES = 30;

    /** Cheaper options tried for the meal giving up money in a pair move. */
    static final int PAIR_OPTIONS = 8;

    /** Richest and poorest days paired up in a pair move. */
    static final int PAIR_DAYS = 3;

    /** How many of the best alternatives a swap chooses among. */
    static final int SWAP_CHOICES = 5;

    // Cost weights. Calories dominate; the rest break ties between good plans.
    static final double EMPTY_MEAL = 400;
    static final double OUTSIDE_WINDOW = 150;
    static final double PER_KCAL_OUTSIDE = 1.0;
    /** Grows the cost of a day the further it is off, so a shortfall is spread instead of starving one day. */
    static final double OUTSIDE_SQUARED = 1.0 / 400;
    static final double PER_KCAL_INSIDE = 0.02;
    static final double BALANCE = 0.15;
    static final double PER_DISH = 6;
    static final double RATING = 3;
    static final double PREFER = 60;
    static final double REPEAT = 25;
    static final double OVER_ALLOWANCE = 20;
    static final double PRICE = 0.3;

    /**
     * With a price cap, the search first treats overspending as a cost per
     * dollar instead of a hard rule, so money can move between days; these are
     * the costs tried. The result is then brought back under the cap.
     */
    static final double[] OVERSPEND_COSTS = { 2, 6, 20 };

    /**
     * What to plan.
     *
     * @param weekStart
     *            the first day
     * @param dishes
     *            the dishes the plan may use, already safe and in stock (see
     *            {@link #eligibleDishes})
     * @param constraints
     *            target, cap and the customer's adjustments
     * @param locked
     *            meals the customer locked; kept exactly as they are
     * @param seed
     *            fixes the order dishes are tried in
     */
    public record Input(LocalDate weekStart, List<Dish> dishes, PlanConstraints constraints,
            Map<MealSlot, List<Dish>> locked, long seed) {

        /**
         * Normalizes nulls.
         */
        public Input {
            dishes = dishes == null ? List.of() : List.copyOf(dishes);
            locked = locked == null ? Map.of() : Map.copyOf(locked);
        }
    }

    /**
     * A planned week.
     *
     * @param meals
     *            all 21 meals in time order; skipped or unfillable meals are
     *            empty lists
     * @param report
     *            calories per day, cost and warnings
     */
    public record Result(Map<MealSlot, List<Dish>> meals, PlanEvaluator.Report report) {
    }

    /**
     * Picks the dishes a plan may use: active, in stock, known calories, not
     * avoided, and safe for the restrictions.
     *
     * @param menu
     *            the menu
     * @param restrictions
     *            the customer's saved restrictions, may be null
     * @param constraints
     *            the constraints, for the avoid list
     * @param toDish
     *            turns a food into a dish (with its meal-type tags)
     * @return the eligible dishes, by id
     */
    public static List<Dish> eligibleDishes(final Collection<Food> menu, final String restrictions,
            final PlanConstraints constraints, final java.util.function.Function<Food, Dish> toDish) {
        final List<Dish> dishes = new ArrayList<>();
        for (final Food food : menu) {
            if (food == null || food.getId() == null || !ChatSafetyFilter.isInStock(food)
                    || food.getCalories() == null || food.getCalories() <= 0
                    || constraints.avoidFoodIds().contains(food.getId())
                    || !ChatSafetyFilter.isSafeFor(food, restrictions)) {
                continue;
            }
            dishes.add(toDish.apply(food));
        }
        dishes.sort(Comparator.comparingLong(Dish::id));
        return dishes;
    }

    /**
     * Plans the week.
     *
     * @param input
     *            what to plan
     * @return the plan and its report
     */
    public Result plan(final Input input) {
        if (input.constraints().weeklyPriceCap() == null) {
            final Week week = new Week(input, Map.of(), PRICE);
            greedyFill(week);
            localSearch(week);
            return week.result();
        }
        Week best = null;
        for (final double overspendCost : OVERSPEND_COSTS) {
            final Week week = new Week(input, Map.of(), PRICE);
            greedyFill(week);
            week.overspendCost = overspendCost;
            localSearch(week);
            week.overspendCost = -1;
            repairToCap(week);
            localSearch(week);
            if (!week.allOnTarget()) {
                pairSearch(week);
            }
            if (best == null || week.calorieCost() < best.calorieCost() - 1e-9) {
                best = week;
            }
            if (week.allOnTarget()) {
                break;
            }
        }
        return best.result();
    }

    /** Cuts the meals that lose the fewest calories per dollar saved until the week is under its cap. */
    private void repairToCap(final Week week) {
        while (week.weekPrice > week.cap) {
            int bestSlot = -1;
            Combo bestCombo = null;
            double bestRatio = Double.MAX_VALUE;
            for (int s = 0; s < week.n; s++) {
                final Combo now = week.chosen[s];
                if (!week.active[s] || week.locked[s] || now == null) {
                    continue;
                }
                for (final Combo combo : week.combosFor(s)) {
                    if (combo.price >= now.price || !week.allowedIgnoringCap(s, combo)) {
                        continue;
                    }
                    final double ratio = week.delta(s, combo) / (now.price - combo.price);
                    if (ratio < bestRatio) {
                        bestRatio = ratio;
                        bestSlot = s;
                        bestCombo = combo;
                    }
                }
            }
            if (bestSlot < 0) {
                // Nothing cheaper fits anywhere: empty the most expensive unlocked meal.
                int priciest = -1;
                for (int s = 0; s < week.n; s++) {
                    if (week.active[s] && !week.locked[s] && week.chosen[s] != null
                            && (priciest < 0 || week.chosen[s].price > week.chosen[priciest].price)) {
                        priciest = s;
                    }
                }
                if (priciest < 0) {
                    return;
                }
                week.assign(priciest, null);
            } else {
                week.assign(bestSlot, bestCombo);
            }
        }
    }

    /**
     * Re-picks one meal of an existing plan, leaving every other meal alone.
     *
     * @param input
     *            the same input the plan was made from (dishes and constraints)
     * @param current
     *            the plan's meals now
     * @param slot
     *            the meal to swap
     * @return different dishes for that meal, or empty if nothing else fits
     */
    public Optional<List<Dish>> swap(final Input input, final Map<MealSlot, List<Dish>> current,
            final MealSlot slot) {
        final Week week = new Week(input, current, PRICE);
        final int s = week.indexOf(slot);
        if (s < 0 || !week.active[s]) {
            return Optional.empty();
        }
        final Combo now = week.chosen[s];
        final List<Candidate> options = new ArrayList<>();
        for (final Combo combo : week.combosFor(s)) {
            if ((now == null || !combo.sameDishes(now)) && week.allowed(s, combo)) {
                options.add(new Candidate(combo, week.delta(s, combo)));
            }
        }
        if (options.isEmpty()) {
            return Optional.empty();
        }
        options.sort(Comparator.comparingDouble(Candidate::delta));
        final List<Candidate> best = options.subList(0, Math.min(SWAP_CHOICES, options.size()));
        final long mix = input.seed() ^ slot.hashCode() * 31L ^ (now == null ? 0 : Arrays.hashCode(now.ids));
        return Optional.of(best.get(new Random(mix).nextInt(best.size())).combo().dishes);
    }

    /**
     * Checks whether two meals can trade places.
     *
     * @param input
     *            the input the plan was made from
     * @param current
     *            the plan's meals now
     * @param from
     *            one meal
     * @param to
     *            the other meal
     * @return the reasons the move breaks a rule; empty if it is allowed
     */
    public List<String> moveProblems(final Input input, final Map<MealSlot, List<Dish>> current,
            final MealSlot from, final MealSlot to) {
        final List<String> problems = new ArrayList<>();
        final Week week = new Week(input, current, PRICE);
        final int a = week.indexOf(from);
        final int b = week.indexOf(to);
        if (a < 0 || b < 0) {
            problems.add("Both meals must be in this plan's week.");
            return problems;
        }
        if (a == b) {
            return problems;
        }
        if (!week.active[a] || !week.active[b]) {
            problems.add("You skip " + (week.active[a] ? to : from).mealType().toLowerCase() + " in this plan.");
            return problems;
        }
        final List<Dish> fromDishes = current.getOrDefault(from, List.of());
        final List<Dish> toDishes = current.getOrDefault(to, List.of());
        for (final Dish dish : fromDishes) {
            if (!dish.fits(to.mealType())) {
                problems.add(dish.name() + " isn't served at " + to.mealType().toLowerCase() + ".");
            }
        }
        for (final Dish dish : toDishes) {
            if (!dish.fits(from.mealType())) {
                problems.add(dish.name() + " isn't served at " + from.mealType().toLowerCase() + ".");
            }
        }
        final Map<MealSlot, List<Dish>> moved = new HashMap<>(current);
        moved.put(to, fromDishes);
        moved.put(from, toDishes);
        final Week after = new Week(input, moved, PRICE);
        for (int s = 0; s < after.n; s++) {
            final int next = after.nextActive[s];
            if (after.active[s] && next >= 0 && after.chosen[s] != null && after.chosen[next] != null
                    && after.chosen[s].sharesWith(after.chosen[next])) {
                problems.add("That would put the same dish in two meals in a row.");
                break;
            }
        }
        return problems;
    }

    // Search

    private void greedyFill(final Week week) {
        final List<Integer> open = new ArrayList<>();
        for (int s = 0; s < week.n; s++) {
            if (week.active[s] && !week.locked[s]) {
                open.add(s);
            }
        }
        for (int i = 0; i < open.size(); i++) {
            final int s = open.get(i);
            int reserve = 0;
            for (int j = i + 1; j < open.size(); j++) {
                reserve += week.cheapest(open.get(j));
            }
            // With a cap, each meal aims for an even share of the money left.
            final double allowance = week.cap == null ? Double.MAX_VALUE
                    : (week.cap - week.weekPrice) / (double) (open.size() - i);
            Combo best = null;
            double bestScore = Double.MAX_VALUE;
            for (final Combo combo : week.combosFor(s)) {
                if (!week.allowed(s, combo)) {
                    continue;
                }
                if (week.cap != null && week.weekPrice + combo.price + reserve > week.cap) {
                    continue;
                }
                final double score = Math.abs(combo.calories - week.slotTarget[s]) + combo.fixedCost
                        + week.priceWeight * combo.price + week.repeatCost(s, combo)
                        + OVER_ALLOWANCE * Math.max(0, combo.price - allowance);
                if (score < bestScore - 1e-9) {
                    bestScore = score;
                    best = combo;
                }
            }
            if (best != null) {
                week.assign(s, best);
            }
        }
    }

    private void localSearch(final Week week) {
        for (int pass = 0; pass < MAX_PASSES; pass++) {
            boolean improved = false;
            final List<Integer> order = new ArrayList<>();
            for (int s = 0; s < week.n; s++) {
                if (week.active[s] && !week.locked[s]) {
                    order.add(s);
                }
            }
            Collections.shuffle(order, new Random(week.seed + pass));
            for (final int s : order) {
                Combo best = null;
                double bestDelta = -1e-9;
                for (final Combo combo : week.combosFor(s)) {
                    if (week.chosen[s] != null && combo.sameDishes(week.chosen[s])) {
                        continue;
                    }
                    if (!week.allowed(s, combo)) {
                        continue;
                    }
                    final double delta = week.delta(s, combo);
                    if (delta < bestDelta) {
                        bestDelta = delta;
                        best = combo;
                    }
                }
                if (best != null) {
                    week.assign(s, best);
                    improved = true;
                }
            }
            if (!improved) {
                return;
            }
        }
    }

    /**
     * Under a tight cap, a single meal change can't move money from a day
     * that is on target to a day that is short: making one meal cheaper and
     * another dearer only pays off together. This tries such pairs between the
     * richest and the poorest days, keeping the week under the cap, so a
     * shortfall is spread instead of landing on a few days.
     */
    private void pairSearch(final Week week) {
        for (int pass = 0; pass < MAX_PAIR_PASSES; pass++) {
            final List<Integer> days = new ArrayList<>();
            for (int d = 0; d < MealSlot.DAYS; d++) {
                days.add(d);
            }
            days.sort(Comparator.comparingInt(d -> week.dayCalories[d]));
            double bestGain = -1e-6;
            int bestA = -1;
            int bestB = -1;
            Combo bestComboA = null;
            Combo bestComboB = null;
            for (int r = 0; r < PAIR_DAYS; r++) {
                final int rich = days.get(days.size() - 1 - r);
                for (int a = rich * 3; a < rich * 3 + 3; a++) {
                    final Combo nowA = week.chosen[a];
                    if (!week.active[a] || week.locked[a] || nowA == null) {
                        continue;
                    }
                    final List<Candidate> cheaper = new ArrayList<>();
                    for (final Combo combo : week.combosFor(a)) {
                        if (combo.price < nowA.price && week.allowedIgnoringCap(a, combo)) {
                            cheaper.add(new Candidate(combo, week.delta(a, combo)));
                        }
                    }
                    cheaper.sort(Comparator.comparingDouble(Candidate::delta));
                    for (final Candidate give : cheaper.subList(0, Math.min(PAIR_OPTIONS, cheaper.size()))) {
                        week.assign(a, give.combo());
                        for (int q = 0; q < PAIR_DAYS; q++) {
                            final int poor = days.get(q);
                            if (poor == rich) {
                                continue;
                            }
                            for (int b = poor * 3; b < poor * 3 + 3; b++) {
                                if (!week.active[b] || week.locked[b]) {
                                    continue;
                                }
                                for (final Combo take : week.combosFor(b)) {
                                    if (week.chosen[b] != null && take.sameDishes(week.chosen[b])
                                            || !week.allowed(b, take)) {
                                        continue;
                                    }
                                    final double gain = give.delta() + week.delta(b, take);
                                    if (gain < bestGain) {
                                        bestGain = gain;
                                        bestA = a;
                                        bestB = b;
                                        bestComboA = give.combo();
                                        bestComboB = take;
                                    }
                                }
                            }
                        }
                        week.assign(a, nowA);
                    }
                }
            }
            if (bestA < 0) {
                return;
            }
            week.assign(bestA, bestComboA);
            week.assign(bestB, bestComboB);
        }
    }

    /** A meal option and how much it would change the plan's cost. */
    private record Candidate(Combo combo, double delta) {
    }

    /** One meal's dishes, with totals worked out once. */
    private static final class Combo {
        final List<Dish> dishes;
        final long[] ids;
        final int calories;
        final int price;
        final double fixedCost;

        Combo(final List<Dish> dishes, final PlanConstraints constraints) {
            this.dishes = List.copyOf(dishes);
            this.ids = dishes.stream().mapToLong(Dish::id).sorted().toArray();
            int cal = 0;
            int cost = 0;
            double fixed = PER_DISH * dishes.size();
            for (final Dish d : dishes) {
                cal += d.calories();
                cost += d.price();
                fixed -= RATING * d.rating();
                if (constraints.preferFoodIds().contains(d.id())) {
                    fixed -= PREFER;
                }
            }
            this.calories = cal;
            this.price = cost;
            this.fixedCost = fixed;
        }

        boolean has(final long id) {
            return Arrays.binarySearch(ids, id) >= 0;
        }

        boolean sharesWith(final Combo other) {
            for (final long id : other.ids) {
                if (has(id)) {
                    return true;
                }
            }
            return false;
        }

        boolean sameDishes(final Combo other) {
            return Arrays.equals(ids, other.ids);
        }
    }

    /** The plan being built: which dishes are in each of the 21 meals, plus running totals. */
    private final class Week {
        final List<MealSlot> slots;
        final int n;
        final boolean[] active;
        final boolean[] locked;
        final Combo[] chosen;
        final double[] slotTarget;
        final int[] prevActive;
        final int[] nextActive;
        final int[] dayCalories = new int[MealSlot.DAYS];
        final Map<Long, Integer> counts = new HashMap<>();
        final Map<String, List<Combo>> combos = new HashMap<>();
        final Map<String, Integer> cheapest = new HashMap<>();
        final PlanConstraints constraints;
        final int target;
        final Integer cap;
        final long seed;
        final int safeDishCount;
        final double priceWeight;
        /** While at least 0, overspending is a cost per dollar instead of breaking a rule. */
        double overspendCost = -1;
        int weekPrice;

        Week(final Input input, final Map<MealSlot, List<Dish>> current, final double priceWeight) {
            this.priceWeight = priceWeight;
            this.constraints = input.constraints();
            this.target = constraints.dailyCalorieTarget();
            this.cap = constraints.weeklyPriceCap();
            this.seed = input.seed();
            this.safeDishCount = input.dishes().size();
            this.slots = MealSlot.week(input.weekStart());
            this.n = slots.size();
            this.active = new boolean[n];
            this.locked = new boolean[n];
            this.chosen = new Combo[n];
            this.slotTarget = new double[n];
            this.prevActive = new int[n];
            this.nextActive = new int[n];

            double activeShare = 0;
            for (final String meal : MealSlot.MEALS_IN_ORDER) {
                if (!constraints.skipMeals().contains(meal)) {
                    activeShare += SHARE.get(meal);
                }
            }
            for (int s = 0; s < n; s++) {
                final MealSlot slot = slots.get(s);
                active[s] = !constraints.skipMeals().contains(slot.mealType());
                slotTarget[s] = active[s] ? target * SHARE.get(slot.mealType()) / activeShare : 0;
                final List<Dish> lockedDishes = input.locked().get(slot);
                final List<Dish> existing = lockedDishes != null ? lockedDishes : current.get(slot);
                locked[s] = lockedDishes != null;
                if (active[s] && existing != null && !existing.isEmpty()) {
                    chosen[s] = new Combo(existing, constraints);
                }
            }
            int last = -1;
            for (int s = 0; s < n; s++) {
                prevActive[s] = active[s] ? last : -1;
                if (active[s]) {
                    last = s;
                }
            }
            last = -1;
            for (int s = n - 1; s >= 0; s--) {
                nextActive[s] = active[s] ? last : -1;
                if (active[s]) {
                    last = s;
                }
            }
            buildCombos(input.dishes());
            recount();
        }

        private void buildCombos(final List<Dish> dishes) {
            final Random random = new Random(seed);
            for (final String meal : MealSlot.MEALS_IN_ORDER) {
                final List<Dish> fit = new ArrayList<>();
                for (final Dish d : dishes) {
                    if (d.fits(meal)) {
                        fit.add(d);
                    }
                }
                if (fit.size() > MAX_DISHES_PER_MEAL_TYPE) {
                    fit.sort(Comparator.comparingDouble(Dish::rating).reversed().thenComparingLong(Dish::id));
                    fit.subList(MAX_DISHES_PER_MEAL_TYPE, fit.size()).clear();
                }
                Collections.shuffle(fit, random);
                final List<Combo> list = new ArrayList<>();
                final int k = fit.size();
                for (int i = 0; i < k; i++) {
                    list.add(new Combo(List.of(fit.get(i)), constraints));
                    for (int j = i + 1; j < k; j++) {
                        list.add(new Combo(List.of(fit.get(i), fit.get(j)), constraints));
                        for (int l = j + 1; l < k; l++) {
                            list.add(new Combo(List.of(fit.get(i), fit.get(j), fit.get(l)), constraints));
                        }
                    }
                }
                combos.put(meal, list);
                cheapest.put(meal, list.stream().mapToInt(c -> c.price).min().orElse(0));
            }
        }

        int indexOf(final MealSlot slot) {
            return slots.indexOf(slot);
        }

        List<Combo> combosFor(final int s) {
            return combos.getOrDefault(slots.get(s).mealType(), List.of());
        }

        int cheapest(final int s) {
            return cheapest.getOrDefault(slots.get(s).mealType(), 0);
        }

        void recount() {
            counts.clear();
            Arrays.fill(dayCalories, 0);
            weekPrice = 0;
            for (int s = 0; s < n; s++) {
                if (chosen[s] == null) {
                    continue;
                }
                dayCalories[s / 3] += chosen[s].calories;
                weekPrice += chosen[s].price;
                for (final Dish d : chosen[s].dishes) {
                    counts.merge(d.id(), 1, Integer::sum);
                }
            }
        }

        void assign(final int s, final Combo combo) {
            final Combo old = chosen[s];
            if (old != null) {
                dayCalories[s / 3] -= old.calories;
                weekPrice -= old.price;
                for (final Dish d : old.dishes) {
                    counts.merge(d.id(), -1, Integer::sum);
                }
            }
            chosen[s] = combo;
            if (combo != null) {
                dayCalories[s / 3] += combo.calories;
                weekPrice += combo.price;
                for (final Dish d : combo.dishes) {
                    counts.merge(d.id(), 1, Integer::sum);
                }
            }
        }

        /** True if putting {@code combo} in meal {@code s} breaks no hard rule. */
        boolean allowed(final int s, final Combo combo) {
            if (!allowedIgnoringCap(s, combo)) {
                return false;
            }
            if (cap != null && overspendCost < 0) {
                final Combo now = chosen[s];
                return weekPrice - (now == null ? 0 : now.price) + combo.price <= cap;
            }
            return true;
        }

        /** True if putting {@code combo} in meal {@code s} breaks no rule other than the price cap. */
        boolean allowedIgnoringCap(final int s, final Combo combo) {
            final Combo now = chosen[s];
            for (final Dish d : combo.dishes) {
                final int others = counts.getOrDefault(d.id(), 0) - (now != null && now.has(d.id()) ? 1 : 0);
                if (others + 1 > constraints.maxRepeats()) {
                    return false;
                }
            }
            final int prev = prevActive[s];
            if (prev >= 0 && chosen[prev] != null && chosen[prev].sharesWith(combo)) {
                return false;
            }
            final int next = nextActive[s];
            return next < 0 || chosen[next] == null || !chosen[next].sharesWith(combo);
        }

        /** How much the plan's cost changes if meal {@code s} becomes {@code combo}. */
        double delta(final int s, final Combo combo) {
            final Combo now = chosen[s];
            final int day = dayCalories[s / 3];
            final int newDay = day - (now == null ? 0 : now.calories) + combo.calories;
            double change = dayCost(newDay) + slotCost(s, combo) - dayCost(day) - slotCost(s, now)
                    + repeatCost(s, combo) - repeatCost(s, now);
            if (cap != null && overspendCost >= 0) {
                final int newPrice = weekPrice - (now == null ? 0 : now.price) + combo.price;
                change += overspendCost * (Math.max(0, newPrice - cap) - Math.max(0, weekPrice - cap));
            }
            return change;
        }

        /** REPEAT for each dish in {@code combo} that is already planned in another meal. */
        double repeatCost(final int s, final Combo combo) {
            if (combo == null) {
                return 0;
            }
            final Combo now = chosen[s];
            double cost = 0;
            for (final Dish d : combo.dishes) {
                final int others = counts.getOrDefault(d.id(), 0) - (now != null && now.has(d.id()) ? 1 : 0);
                if (others > 0) {
                    cost += REPEAT;
                }
            }
            return cost;
        }

        /** How far the plan is from the calorie targets, ignoring taste, price and variety. */
        double calorieCost() {
            double cost = 0;
            for (int day = 0; day < MealSlot.DAYS; day++) {
                cost += dayCost(dayCalories[day]);
            }
            for (int s = 0; s < n; s++) {
                if (active[s] && chosen[s] == null) {
                    cost += EMPTY_MEAL;
                }
            }
            return cost;
        }

        /** True if every day is within the window and no meal is empty. */
        boolean allOnTarget() {
            for (int day = 0; day < MealSlot.DAYS; day++) {
                if (PlanEvaluator.status(dayCalories[day], target) != PlanEvaluator.DayStatus.GREEN) {
                    return false;
                }
            }
            for (int s = 0; s < n; s++) {
                if (active[s] && chosen[s] == null) {
                    return false;
                }
            }
            return true;
        }

        double dayCost(final int calories) {
            final double lo = target * (1 - WINDOW);
            final double hi = target * (1 + WINDOW);
            if (calories >= lo && calories <= hi) {
                return PER_KCAL_INSIDE * Math.abs(calories - target);
            }
            final double outside = calories < lo ? lo - calories : calories - hi;
            return OUTSIDE_WINDOW + PER_KCAL_OUTSIDE * outside + OUTSIDE_SQUARED * outside * outside
                    + PER_KCAL_INSIDE * target * WINDOW;
        }

        double slotCost(final int s, final Combo combo) {
            if (combo == null) {
                return active[s] ? EMPTY_MEAL : 0;
            }
            return BALANCE * Math.abs(combo.calories - slotTarget[s]) + combo.fixedCost + priceWeight * combo.price;
        }

        Result result() {
            final Map<MealSlot, List<Dish>> meals = new LinkedHashMap<>();
            final List<PlanEvaluator.Meal> views = new ArrayList<>();
            for (int s = 0; s < n; s++) {
                final List<Dish> dishes = chosen[s] == null ? List.of() : chosen[s].dishes;
                meals.put(slots.get(s), dishes);
                views.add(new PlanEvaluator.Meal(slots.get(s), chosen[s] == null ? 0 : chosen[s].calories,
                        chosen[s] == null ? 0 : chosen[s].price, dishes.size(), !active[s]));
            }
            return new Result(Collections.unmodifiableMap(meals),
                    PlanEvaluator.evaluate(views, target, cap, safeDishCount));
        }
    }
}
