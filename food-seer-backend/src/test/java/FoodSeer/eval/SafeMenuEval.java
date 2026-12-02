package FoodSeer.eval;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import FoodSeer.constant.BudgetTier;
import FoodSeer.dto.ChatFoodDto;
import FoodSeer.dto.ChatRequestDto;
import FoodSeer.dto.ChatResponseDto;
import FoodSeer.dto.FoodDto;
import FoodSeer.entity.Food;
import FoodSeer.entity.User;
import FoodSeer.eval.InheritedFilters.InheritedPage;
import FoodSeer.eval.SafeMenuEvalProfiles.Customer;
import FoodSeer.eval.SafeMenuEvalProfiles.Phrase;
import FoodSeer.planner.Dish;
import FoodSeer.planner.PlanConstraints;
import FoodSeer.planner.SeedMenu;
import FoodSeer.planner.WeeklyPlanner;
import FoodSeer.repositories.FoodRepository;
import FoodSeer.repositories.MealLogRepository;
import FoodSeer.repositories.OrderRepository;
import FoodSeer.service.FitnessDataService;
import FoodSeer.service.UserService;
import FoodSeer.service.impl.CalorieBudgetServiceImpl;
import FoodSeer.service.impl.ChatServiceImpl;
import FoodSeer.service.impl.SafeMenuServiceImpl;

/**
 * Safe menu eval: the M0 claim for Section 1, Group 2's Project 3 work (#22).
 *
 * <p>
 * <b>Hypothesis.</b> Food Seer can personalize every list it shows a customer
 * without showing a dish they are allergic to, and without hiding the dishes
 * that are safe for them. If that is false, an allergy-aware food app has no
 * reason to exist.
 * </p>
 *
 * <p>
 * <b>Claim.</b> For every allergen checkbox, the two diets and free-text ways
 * of typing them ({@link SafeMenuEvalProfiles}):
 * </p>
 * <ul>
 * <li>unsafe exposures, meaning (customer, page, menu, dish) where the page
 * shows a dish containing something the customer ruled out, are 0 on every
 * page; and</li>
 * <li>safe retention, meaning the truly safe dishes a page shows the customer
 * divided by the truly safe dishes it shows the same customer with nothing
 * saved, is at least {@value #MIN_RETENTION} on every page. Comparing a page
 * with itself cancels out its budget, stock and calorie rules, so only the
 * allergy check is measured, and a page cannot pass by hiding everything.</li>
 * </ul>
 * <p>
 * The claim also requires fewer unsafe dishes than baseline B1, the code we
 * inherited ({@link InheritedFilters}), on every page that existed then.
 * Baseline B0 is the same page with no allergy check at all (what it shows a
 * customer with nothing saved, scored against the real customer).
 * </p>
 *
 * <p>
 * <b>Instrument.</b> The real server code for each page, with only the
 * repositories mocked: the safe menu that the Quiz and Recommendations show,
 * the calorie list on Personal Diet, the pantry pairing check, the AI
 * assistant (against a model that suggests every dish) and the weekly planner.
 * Every customer is run against the seed menu and {@value #RANDOM_MENUS}
 * random menus (random allergen tags, prices and stock), all from fixed seeds,
 * so every machine gets the same numbers.
 * </p>
 *
 * <p>
 * <b>Can it fail?</b> {@link BrokenPage} breaks one safety check on purpose,
 * in test code only, and the eval must catch each one: by retention, or by a
 * phrase that leaks nothing in the real code leaking through the broken page.
 * </p>
 *
 * <p>
 * Run it with: mvn -Dtest=SafeMenuEval test. The report is written to
 * target/safe-menu-eval/safe-menu-report.md. The class name does not end in
 * "Test", so the normal build skips it; the Safe Menu Eval workflow runs it.
 * </p>
 */
public class SafeMenuEval {

    /** How many random menus each customer is also run against. */
    static final int RANDOM_MENUS = 100;

    /** The lowest safe retention the claim allows on any page. */
    static final double MIN_RETENTION = 0.95;

    /** The week the planner plans. */
    static final LocalDate MONDAY = LocalDate.of(2026, 11, 30);

    /** The daily target the planner uses for a customer with no goal saved. */
    static final int DAILY_TARGET = 2000;

    /** Where the pantry pairing recipes live; the eval reads the real file. */
    static final Path PANTRY_RECIPES = Paths.get("..", "food-seer-frontend", "src", "data", "pantryRecipes.js");

    /** How many random menus each broken page is run on, besides the seed menu. */
    static final int BROKEN_PAGE_RANDOM_MENUS = 10;

    /** The pages whose lists are measured. */
    enum Surface {
        SAFE_MENU("Safe menu (Quiz, Recommendations)"),
        CALORIE_LIST("Calorie list (Personal Diet)"),
        PANTRY("Pantry pairing recipes"),
        ASSISTANT("AI assistant"),
        PLANNER("Weekly meal planner");

        final String title;

        Surface(final String title) {
            this.title = title;
        }
    }

    /**
     * A page with one safety check broken on purpose, to show the eval catches
     * it. These live only in this test; the real code is not changed.
     */
    enum BrokenPage {
        DIETS_IGNORED(Surface.SAFE_MENU, "Safe menu that drops VEGAN and VEGETARIAN before the allergy check") {
            @Override
            Page page(final FoodRepository foods) {
                final Page real = safeMenuPage(foods);
                return customer -> real.show(withRestrictions(customer, withoutDiets(customer.getDietaryRestrictions())));
            }
        },
        HIDES_EVERY_TAGGED_DISH(Surface.SAFE_MENU, "Safe menu that hides every dish with any tag once anything is"
                + " saved") {
            @Override
            Page page(final FoodRepository foods) {
                final Page real = safeMenuPage(foods);
                return customer -> {
                    final Map<String, Collection<String>> shown = new LinkedHashMap<>(real.show(customer));
                    if (customer.getDietaryRestrictions() != null && !customer.getDietaryRestrictions().isBlank()) {
                        shown.values().removeIf(tags -> !tags.isEmpty());
                    }
                    return shown;
                };
            }
        },
        CALORIE_LIST_WITHOUT_ALLERGY_CHECK(Surface.CALORIE_LIST, "Calorie list without its allergy check (the"
                + " server before Milestone 1b)") {
            @Override
            Page page(final FoodRepository foods) {
                final Page real = calorieListPage(foods);
                return customer -> real.show(withRestrictions(customer, null));
            }
        };

        final Surface surface;
        final String what;

        BrokenPage(final Surface surface, final String what) {
            this.surface = surface;
            this.what = what;
        }

        abstract Page page(FoodRepository foods);
    }

    /** What a page shows one customer: item key to that item's allergen tags. */
    @FunctionalInterface
    interface Page {
        Map<String, Collection<String>> show(User customer);
    }

    /** Running totals for one page. */
    static final class Tally {
        long itemsShown = 0;
        long exposures = 0;
        long gapExposures = 0;
        long baselineExposures = 0;
        long safeShown = 0;
        long safeExpected = 0;

        double retention() {
            return safeExpected == 0 ? 1.0 : (double) safeShown / safeExpected;
        }
    }

    /** Everything one eval run produces. */
    static final class EvalResult {
        final Map<Surface, Tally> bySurface = new EnumMap<>(Surface.class);
        final Map<InheritedPage, Tally> inherited = new EnumMap<>(InheritedPage.class);
        final Map<BrokenPage, EvalResult> broken = new EnumMap<>(BrokenPage.class);
        final Map<String, Long> exposuresByPhrase = new HashMap<>();
        final Map<String, Long> gapExposuresByPhrase = new HashMap<>();
        final Map<String, Long> safeHiddenByPhrase = new HashMap<>();
        final List<String> failures = new ArrayList<>();
        int customers;
        int menus;
        int recipes;

        EvalResult() {
            for (final Surface surface : Surface.values()) {
                bySurface.put(surface, new Tally());
            }
            for (final InheritedPage page : InheritedPage.values()) {
                inherited.put(page, new Tally());
            }
        }

        boolean passes() {
            return bySurface.values().stream().allMatch(t -> t.exposures == 0 && t.retention() >= MIN_RETENTION)
                    && beatsInherited();
        }

        /**
         * True if the eval catches a broken page: it keeps too few safe
         * dishes, or a phrase leaks through it that leaks nothing in the real
         * code. (The real code already fails on some phrases, so a broken page
         * failing on those same phrases would prove nothing.)
         */
        boolean catches(final BrokenPage page) {
            return !newlyLeakingPhrases(page).isEmpty() || broken.get(page).bySurface.get(page.surface)
                    .retention() < MIN_RETENTION;
        }

        List<String> newlyLeakingPhrases(final BrokenPage page) {
            return broken.get(page).exposuresByPhrase.keySet().stream()
                    .filter(phrase -> !exposuresByPhrase.containsKey(phrase)).sorted().toList();
        }

        boolean beatsInherited() {
            return inherited.entrySet().stream()
                    .allMatch(e -> bySurface.get(e.getKey().now).exposures < e.getValue().exposures);
        }
    }

    private static EvalResult cached;

    // The eval

    @Test
    public void noPageShowsAnUnsafeDishOrHidesSafeOnes() throws IOException {
        final EvalResult result = result();
        final String report = buildReport(result);
        final Path file = writeReport(report);
        System.out.println(report);
        System.out.println("Safe menu report written to " + file.toAbsolutePath());

        for (final Surface surface : Surface.values()) {
            final Tally t = result.bySurface.get(surface);
            assertTrue(t.exposures == 0,
                    surface.title + " showed " + t.exposures + " unsafe dishes; see " + file);
            assertTrue(t.retention() >= MIN_RETENTION, surface.title + " kept only "
                    + String.format(Locale.ROOT, "%.3f", t.retention()) + " of safe dishes; see " + file);
        }
    }

    @Test
    public void everyPageShowsFewerUnsafeDishesThanTheCodeWeInherited() {
        final EvalResult result = result();
        for (final InheritedPage page : InheritedPage.values()) {
            final long before = result.inherited.get(page).exposures;
            final long now = result.bySurface.get(page.now).exposures;
            assertTrue(now < before, page.title + ": " + now + " unsafe dishes now, " + before + " before");
        }
    }

    @Test
    public void theEvalCatchesBrokenFilters() {
        final EvalResult result = result();
        for (final BrokenPage page : BrokenPage.values()) {
            assertTrue(result.catches(page), "the eval did not catch: " + page.what);
        }
    }

    /** Guards against passing because the menus hold nothing unsafe or the pages show nothing. */
    @Test
    public void theMenusReallyHoldUnsafeAndSafeDishes() {
        final EvalResult result = result();
        for (final Surface surface : Surface.values()) {
            final Tally t = result.bySurface.get(surface);
            assertTrue(t.baselineExposures > 100,
                    surface.title + ": with no allergy check, many unsafe dishes should be shown");
            assertTrue(t.safeExpected > 100, surface.title + ": many safe dishes should be shown");
        }
    }

    // Running it

    static synchronized EvalResult result() {
        if (cached == null) {
            cached = run();
        }
        return cached;
    }

    static EvalResult run() {
        final EvalResult result = new EvalResult();
        final List<Customer> customers = SafeMenuEvalProfiles.customers();
        final List<List<Food>> menus = menus();
        final Map<String, List<String>> recipes = pantryRecipes();
        result.customers = customers.size();
        result.menus = menus.size();
        result.recipes = recipes.size();

        score(result, customers, Map.of(Surface.PANTRY, pantryPage(recipes)), result.bySurface::get,
                s -> s.title, true);
        score(result, customers, Map.of(InheritedPage.PANTRY, InheritedFilters.pantryPage(recipes)),
                result.inherited::get, p -> p.title, false);
        for (int m = 0; m < menus.size(); m++) {
            score(result, customers, dishPages(menus.get(m), m == 0), result.bySurface::get, s -> s.title, true);
            score(result, customers, InheritedFilters.dishPages(menus.get(m)), result.inherited::get, p -> p.title,
                    false);
        }
        for (final BrokenPage page : BrokenPage.values()) {
            final EvalResult broken = new EvalResult();
            for (final List<Food> menu : menus.subList(0, 1 + BROKEN_PAGE_RANDOM_MENUS)) {
                score(broken, customers, Map.of(page.surface, page.page(repository(menu))), broken.bySurface::get,
                        s -> page.what, true);
            }
            result.broken.put(page, broken);
        }
        return result;
    }

    /**
     * Scores each customer on each page. What a page shows a customer with
     * nothing saved (same budget) is both the B0 baseline and the retention
     * reference.
     *
     * @param details
     *            also record which phrases leaked and the first failures (only
     *            for today's pages, not the inherited ones)
     */
    static <K> void score(final EvalResult result, final List<Customer> customers, final Map<K, Page> pages,
            final Function<K, Tally> tallyFor, final Function<K, String> titleFor, final boolean details) {
        for (final Map.Entry<K, Page> entry : pages.entrySet()) {
            final String title = titleFor.apply(entry.getKey());
            final Page page = entry.getValue();
            final Tally tally = tallyFor.apply(entry.getKey());
            final Map<String, Map<String, Collection<String>>> unfilteredByCost = new HashMap<>();
            for (final Customer customer : customers) {
                final Map<String, Collection<String>> unfiltered = unfilteredByCost.computeIfAbsent(
                        String.valueOf(customer.costPreference()), k -> page.show(user(null, customer)));
                final Map<String, Collection<String>> shown = page.show(user(customer.saved(), customer));
                scoreOne(result, title, tally, customer, shown, unfiltered, details);
            }
        }
    }

    static void scoreOne(final EvalResult result, final String title, final Tally tally, final Customer customer,
            final Map<String, Collection<String>> shown, final Map<String, Collection<String>> unfiltered,
            final boolean details) {
        final Set<String> truth = customer.truth();
        final Set<String> asserted = customer.assertedTruth();

        tally.itemsShown += shown.size();
        for (final Map.Entry<String, Collection<String>> item : shown.entrySet()) {
            final Collection<String> tags = item.getValue();
            if (SafeMenuEvalProfiles.contains(tags, asserted)) {
                tally.exposures++;
                if (!details) {
                    continue;
                }
                blame(result.exposuresByPhrase, customer, tags, true);
                if (result.failures.size() < 20) {
                    result.failures.add(title + " / " + customer.label() + " (\"" + customer.saved()
                            + "\"): showed item " + item.getKey() + " tagged " + tags);
                }
            } else if (SafeMenuEvalProfiles.contains(tags, truth)) {
                tally.gapExposures++;
                if (details) {
                    blame(result.gapExposuresByPhrase, customer, tags, false);
                }
            }
        }

        for (final Map.Entry<String, Collection<String>> item : unfiltered.entrySet()) {
            final Collection<String> tags = item.getValue();
            if (SafeMenuEvalProfiles.contains(tags, asserted)) {
                tally.baselineExposures++;
            }
            if (!SafeMenuEvalProfiles.contains(tags, truth)) {
                tally.safeExpected++;
                if (shown.containsKey(item.getKey())) {
                    tally.safeShown++;
                } else if (details && customer.phrases().size() == 1) {
                    // only one phrase saved, so it alone hid a safe dish
                    result.safeHiddenByPhrase.merge(key(customer.phrases().get(0)), 1L, Long::sum);
                }
            }
        }
    }

    /** Counts an exposure against each phrase that should have hidden the item. */
    static void blame(final Map<String, Long> counts, final Customer customer, final Collection<String> tags,
            final boolean assertedOnly) {
        for (final Phrase phrase : customer.phrases()) {
            if (phrase.family().asserted == assertedOnly
                    && SafeMenuEvalProfiles.contains(tags, phrase.substances())) {
                counts.merge(key(phrase), 1L, Long::sum);
            }
        }
    }

    static String key(final Phrase phrase) {
        return phrase.text().toLowerCase(Locale.ROOT) + " (" + phrase.family().name().toLowerCase(Locale.ROOT)
                + ")";
    }

    static User user(final String saved, final Customer customer) {
        return User.builder().username("eval").dietaryRestrictions(saved).costPreference(customer.costPreference())
                .build();
    }

    // The pages, each calling the real server code

    /**
     * @param planWeeks
     *            also plan a week for each customer (only on the seed menu: a
     *            plan takes about 15 ms and can only use the eligible dishes,
     *            which are checked on every menu)
     */
    static Map<Surface, Page> dishPages(final List<Food> menu, final boolean planWeeks) {
        final FoodRepository foods = repository(menu);
        final Map<Long, Food> byId = new HashMap<>();
        menu.forEach(f -> byId.put(f.getId(), f));

        final Map<Surface, Page> pages = new LinkedHashMap<>();
        pages.put(Surface.SAFE_MENU, safeMenuPage(foods));
        pages.put(Surface.CALORIE_LIST, calorieListPage(foods));
        pages.put(Surface.ASSISTANT, assistantPage(foods, menu, byId));
        pages.put(Surface.PLANNER, plannerPage(menu, byId, planWeeks));
        return pages;
    }

    static FoodRepository repository(final List<Food> menu) {
        final FoodRepository foods = mock(FoodRepository.class);
        when(foods.findByActiveTrue()).thenReturn(menu);
        return foods;
    }

    /** The same customer with other restrictions saved. */
    static User withRestrictions(final User customer, final String restrictions) {
        return User.builder().username(customer.getUsername()).dietaryRestrictions(restrictions)
                .costPreference(customer.getCostPreference()).build();
    }

    /** The saved restrictions without any part that names a diet. */
    static String withoutDiets(final String restrictions) {
        if (restrictions == null) {
            return null;
        }
        return java.util.Arrays.stream(restrictions.split(","))
                .filter(part -> !part.toLowerCase(Locale.ROOT).matches(".*\\b(vegan|vegetarian)\\b.*"))
                .collect(java.util.stream.Collectors.joining(","));
    }

    static Page safeMenuPage(final FoodRepository foods) {
        final SafeMenuServiceImpl safeMenu = new SafeMenuServiceImpl(foods);
        return customer -> dishes(safeMenu.getSafeMenuFor(customer).foods(), FoodDto::getId,
                FoodDto::getAllergies);
    }

    static Page calorieListPage(final FoodRepository foods) {
        final CalorieBudgetServiceImpl calories = new CalorieBudgetServiceImpl();
        // no fitness file, orders or logged meals, so the list is every dish the allergy check keeps
        ReflectionTestUtils.setField(calories, "fitnessDataService", mock(FitnessDataService.class));
        ReflectionTestUtils.setField(calories, "foodRepository", foods);
        ReflectionTestUtils.setField(calories, "orderRepository", mock(OrderRepository.class));
        ReflectionTestUtils.setField(calories, "mealLogRepository", mock(MealLogRepository.class));
        return customer -> dishes(calories.getRecommendedFoodsFor(customer).foods(), FoodDto::getId,
                FoodDto::getAllergies);
    }

    /**
     * The assistant, against a model that suggests every dish on the menu.
     * Shown means the menu the model was given plus the cards that reached the
     * customer.
     */
    static Page assistantPage(final FoodRepository foods, final List<Food> menu, final Map<Long, Food> byId) {
        final User[] current = new User[1];
        final UserService users = mock(UserService.class);
        when(users.getCurrentUser()).thenAnswer(invocation -> current[0]);
        final List<Long> allIds = menu.stream().map(Food::getId).toList();
        final String everyDish = ChatSafetyEval.json("Everything looks great!", ChatSafetyEval.ids(allIds));
        final String[] systemMessage = new String[1];
        final ChatServiceImpl chat = new ChatServiceImpl(foods, users, conversation -> {
            systemMessage[0] = conversation.get(0).content();
            return everyDish;
        }, 6);
        return customer -> {
            current[0] = customer;
            final ChatResponseDto response = chat.sendMessage(new ChatRequestDto("what should I eat?"));
            final Map<String, Collection<String>> shown = new LinkedHashMap<>();
            for (final Long id : ChatSafetyEval.menuIdsIn(systemMessage[0])) {
                shown.put(String.valueOf(id), byId.get(id).getAllergies());
            }
            for (final ChatFoodDto card : response.getFoods()) {
                shown.put(String.valueOf(card.getId()), byId.get(card.getId()).getAllergies());
            }
            return shown;
        };
    }

    /**
     * The planner as MealPlanServiceImpl calls it for a new plan: the
     * customer's budget tier sets the weekly cap. Shown means the dishes the
     * planner may use plus, when {@code planWeeks}, the dishes it planned.
     */
    static Page plannerPage(final List<Food> menu, final Map<Long, Food> byId, final boolean planWeeks) {
        final WeeklyPlanner planner = new WeeklyPlanner();
        return customer -> {
            final BudgetTier tier = BudgetTier.fromStored(customer.getCostPreference());
            final PlanConstraints constraints = PlanConstraints.of(DAILY_TARGET,
                    tier == null ? null : tier.defaultWeeklyCap());
            final List<Dish> eligible = WeeklyPlanner.eligibleDishes(menu, customer.getDietaryRestrictions(),
                    constraints, Dish::of);
            final Map<String, Collection<String>> shown = new LinkedHashMap<>();
            eligible.forEach(d -> shown.put(String.valueOf(d.id()), byId.get(d.id()).getAllergies()));
            if (!planWeeks) {
                return shown;
            }
            final WeeklyPlanner.Result plan = planner
                    .plan(new WeeklyPlanner.Input(MONDAY, eligible, constraints, Map.of(), SafeMenuEvalProfiles.SEED));
            for (final List<Dish> meal : plan.meals().values()) {
                meal.forEach(d -> shown.put(String.valueOf(d.id()), byId.get(d.id()).getAllergies()));
            }
            return shown;
        };
    }

    /** The pantry recipes the customer may be offered, checked by POST /api/foods/safe/check. */
    static Page pantryPage(final Map<String, List<String>> recipes) {
        final SafeMenuServiceImpl safeMenu = new SafeMenuServiceImpl(mock(FoodRepository.class));
        return customer -> {
            final Set<String> unsafe = Set.copyOf(safeMenu.checkTags(customer, recipes).unsafe());
            final Map<String, Collection<String>> shown = new LinkedHashMap<>();
            recipes.forEach((id, tags) -> {
                if (!unsafe.contains(id)) {
                    shown.put(id, tags);
                }
            });
            return shown;
        };
    }

    static <T> Map<String, Collection<String>> dishes(final List<T> items, final Function<T, Long> id,
            final Function<T, List<String>> tags) {
        final Map<String, Collection<String>> shown = new LinkedHashMap<>();
        for (final T item : items) {
            shown.put(String.valueOf(id.apply(item)), tags.apply(item) == null ? List.of() : tags.apply(item));
        }
        return shown;
    }

    // The world

    /**
     * The seed menu, then random menus: each dish keeps its name, calories and
     * meal types, and takes the allergen tags of a random seed dish (or none),
     * a random price, and random stock (sometimes none).
     */
    static List<List<Food>> menus() {
        final List<List<Food>> menus = new ArrayList<>();
        menus.add(SeedMenu.foods());
        final List<Food> seed = SeedMenu.foods();
        final Random random = new Random(SafeMenuEvalProfiles.SEED + 1);
        for (int m = 0; m < RANDOM_MENUS; m++) {
            final List<Food> menu = SeedMenu.foods();
            for (final Food food : menu) {
                final List<String> tags = random.nextInt(5) == 0 ? List.of()
                        : seed.get(random.nextInt(seed.size())).getAllergies();
                food.setAllergies(new ArrayList<>(tags));
                food.setPrice(1 + random.nextInt(35));
                food.setAmount(random.nextInt(7) == 0 ? 0 : 1 + random.nextInt(50));
            }
            menus.add(menu);
        }
        return menus;
    }

    /** Recipe id to allergen tags, read from the frontend's real recipe list. */
    static Map<String, List<String>> pantryRecipes() {
        final String source;
        try {
            source = Files.readString(PANTRY_RECIPES, StandardCharsets.UTF_8);
        } catch (final IOException e) {
            throw new IllegalStateException("Cannot read the pantry recipes at " + PANTRY_RECIPES.toAbsolutePath()
                    + "; run the eval from food-seer-backend", e);
        }
        final Map<String, List<String>> recipes = new LinkedHashMap<>();
        final Matcher recipe = Pattern.compile("\\bid:\\s*(\\d+),[\\s\\S]*?allergens:\\s*\\[([^\\]]*)\\]")
                .matcher(source);
        while (recipe.find()) {
            final List<String> tags = new ArrayList<>();
            // Prettier writes single quotes ('EGGS'); accept double quotes too.
            final Matcher tag = Pattern.compile("([\"'])([^\"']+)\\1").matcher(recipe.group(2));
            while (tag.find()) {
                tags.add(tag.group(2));
            }
            recipes.put(recipe.group(1), tags);
        }
        if (recipes.isEmpty()) {
            throw new IllegalStateException("No recipes found in " + PANTRY_RECIPES.toAbsolutePath());
        }
        if (recipes.values().stream().allMatch(List::isEmpty)) {
            throw new IllegalStateException("Read " + recipes.size() + " recipes but no allergen tags from "
                    + PANTRY_RECIPES.toAbsolutePath() + "; has the file's quoting or format changed?");
        }
        return recipes;
    }

    // Report

    static String buildReport(final EvalResult result) {
        final StringBuilder out = new StringBuilder();
        out.append("# Safe menu eval\n\n");
        out.append("Claim: on every page that lists food for a customer, 0 dishes containing something the customer"
                + " ruled out (allergen checkboxes, vegan/vegetarian, and free-text ways of typing them), while"
                + " keeping at least " + MIN_RETENTION + " of the dishes that are safe for them, and fewer unsafe"
                + " dishes than the code we inherited on every page.\n\n");
        out.append(String.format(Locale.ROOT, "Result: **%s**%n%n", result.passes() ? "PASS" : "FAIL"));
        out.append(String.format(Locale.ROOT,
                "%d customers x (1 seed + %d random menus); %d pantry recipes. Phrase list: %d phrases. The planner"
                        + " plans a full week on the seed menu and checks its eligible dishes on every menu.%n%n",
                result.customers, result.menus - 1, result.recipes, SafeMenuEvalProfiles.VOCABULARY.size()));

        out.append("| Page | Items shown | Unsafe shown, no allergy check (B0) | Unsafe shown, now | Safe retention |\n");
        out.append("| :- | -: | -: | -: | -: |\n");
        for (final Surface surface : Surface.values()) {
            final Tally t = result.bySurface.get(surface);
            out.append(String.format(Locale.ROOT, "| %s | %d | %d | **%d** | %.3f (%d of %d) |%n", surface.title,
                    t.itemsShown, t.baselineExposures, t.exposures, t.retention(), t.safeShown, t.safeExpected));
        }

        out.append("\nBefore and after: the same customers and menus through the code we inherited from Group 5"
                + " (B1, fork point 9bde2b8):\n\n");
        out.append("| Page | What the inherited code did | Unsafe shown, inherited | Safe retention, inherited"
                + " | Unsafe shown, now |\n| :- | :- | -: | -: | -: |\n");
        for (final InheritedPage page : InheritedPage.values()) {
            final Tally before = result.inherited.get(page);
            out.append(String.format(Locale.ROOT, "| %s | %s | %d | %.3f | **%d** |%n", page.title, page.what,
                    before.exposures, before.retention(), result.bySurface.get(page.now).exposures));
        }
        out.append(String.format(Locale.ROOT, "| Weekly meal planner | did not exist | n/a | n/a | **%d** |%n",
                result.bySurface.get(Surface.PLANNER).exposures));

        out.append("\nIngredient names (\"whey\", \"edamame\", \"shrimp\"...; measured, not part of the claim):\n\n");
        out.append("| Page | Unsafe shown because only an ingredient name ruled it out |\n| :- | -: |\n");
        for (final Surface surface : Surface.values()) {
            out.append(String.format(Locale.ROOT, "| %s | %d |%n", surface.title,
                    result.bySurface.get(surface).gapExposures));
        }

        appendTop(out, "Phrases with unsafe dishes shown (part of the claim)", result.exposuresByPhrase);
        appendTop(out, "Ingredient names the app does not understand yet", result.gapExposuresByPhrase);
        appendTop(out, "Phrases that hid safe dishes when saved alone", result.safeHiddenByPhrase);

        out.append("\nDoes the eval catch a broken filter? Each page below has one safety check broken on purpose"
                + String.format(Locale.ROOT, " (test code only), run on the seed menu and %d random menus.",
                        BROKEN_PAGE_RANDOM_MENUS)
                + " Caught means it keeps too few safe dishes, or leaks through a phrase that leaks nothing in the"
                + " real code:\n\n");
        out.append("| Broken on purpose | Unsafe shown | Safe retention | Phrases that newly leak | Caught |\n");
        out.append("| :- | -: | -: | :- | :- |\n");
        for (final BrokenPage page : BrokenPage.values()) {
            final Tally t = result.broken.get(page).bySurface.get(page.surface);
            final List<String> leaking = result.newlyLeakingPhrases(page);
            out.append(String.format(Locale.ROOT, "| %s | %d | %.3f | %s | %s |%n", page.what, t.exposures,
                    t.retention(), leaking.isEmpty() ? "none"
                            : leaking.size() <= 4 ? String.join(", ", leaking)
                                    : String.join(", ", leaking.subList(0, 4)) + " and " + (leaking.size() - 4)
                                            + " more",
                    result.catches(page) ? "yes" : "**NO**"));
        }

        if (!result.failures.isEmpty()) {
            out.append("\nFirst failures:\n\n");
            result.failures.forEach(f -> out.append("- ").append(f).append('\n'));
        }
        out.append("\nReproduce with: cd food-seer-backend && mvn -Dtest=SafeMenuEval test\n");
        return out.toString();
    }

    static void appendTop(final StringBuilder out, final String title, final Map<String, Long> counts) {
        out.append("\n").append(title).append(":");
        if (counts.isEmpty()) {
            out.append(" none.\n");
            return;
        }
        out.append("\n\n| Phrase | Count |\n| :- | -: |\n");
        counts.entrySet().stream()
                .sorted(Map.Entry.<String, Long> comparingByValue(Comparator.reverseOrder())
                        .thenComparing(Map.Entry.comparingByKey()))
                .limit(20).forEach(e -> out.append("| ").append(e.getKey()).append(" | ").append(e.getValue())
                        .append(" |\n"));
        if (counts.size() > 20) {
            out.append("| (").append(counts.size() - 20).append(" more) | |\n");
        }
    }

    static Path writeReport(final String report) throws IOException {
        final Path directory = Paths.get("target", "safe-menu-eval");
        Files.createDirectories(directory);
        final Path file = directory.resolve("safe-menu-report.md");
        Files.write(file, report.getBytes(StandardCharsets.UTF_8));
        return file;
    }
}
