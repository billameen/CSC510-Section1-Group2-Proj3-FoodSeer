package FoodSeer.eval;

import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import FoodSeer.entity.Food;
import FoodSeer.entity.User;
import FoodSeer.eval.SafeMenuEval.Page;
import FoodSeer.eval.SafeMenuEval.Surface;

/**
 * Baseline B1 for {@link SafeMenuEval}: what each page did in the code
 * Section 1, Group 2 inherited from Group 5 (fork point {@code 9bde2b8}).
 *
 * <p>
 * Each method is a line-for-line Java port of the old filter, with the file it
 * came from. The page filters did not change between the fork point and
 * {@code 9e46420~1}, the commit before Milestone 1b replaced them. The weekly
 * planner did not exist yet, so it has no baseline.
 * </p>
 */
final class InheritedFilters {

    /** An inherited page, and the page that replaced it. */
    enum InheritedPage {
        QUIZ("Quiz", Surface.SAFE_MENU, "Quiz.js read user.preferences, which does not exist, so it filtered"
                + " nothing"),
        RECOMMENDATIONS("Recommendations", Surface.SAFE_MENU, "Recommendations.js: $10/$20/$35 price caps, then an"
                + " exact, lower-case match of each saved word against each tag"),
        PERSONAL_DIET("Personal Diet", Surface.CALORIE_LIST, "the server sent every dish; PersonalDiet.js used the"
                + " same exact match"),
        PANTRY("Pantry pairing", Surface.PANTRY, "pantryMatcher.js: exact match after a 4-entry alias table"),
        ASSISTANT("AI assistant", Surface.ASSISTANT, "ChatServiceImpl sent the whole menu to the model, with no"
                + " allergy check");

        final String title;
        final Surface now;
        final String what;

        InheritedPage(final String title, final Surface now, final String what) {
            this.title = title;
            this.now = now;
            this.what = what;
        }
    }

    private InheritedFilters() {
    }

    /** The inherited dish pages for one menu. */
    static Map<InheritedPage, Page> dishPages(final List<Food> menu) {
        final Map<InheritedPage, Page> pages = new LinkedHashMap<>();
        pages.put(InheritedPage.QUIZ, customer -> quiz(menu));
        pages.put(InheritedPage.RECOMMENDATIONS, customer -> recommendations(menu, customer));
        pages.put(InheritedPage.PERSONAL_DIET, customer -> personalDiet(menu, customer));
        pages.put(InheritedPage.ASSISTANT, customer -> assistant(menu));
        return pages;
    }

    /** The inherited pantry page. */
    static Page pantryPage(final Map<String, List<String>> recipes) {
        return customer -> pantry(recipes, customer);
    }

    /**
     * Quiz.js (9e46420~1, lines 95-185): {@code filterFoodsByPreferences(foods,
     * user.preferences)} returns {@code foods} unchanged when preferences is
     * undefined, which it always was (the user has dietaryRestrictions and
     * costPreference at the top level). The second "verifiedSafe" check used
     * the same empty allergy list. So every dish was a candidate.
     */
    static Map<String, Collection<String>> quiz(final List<Food> menu) {
        return shown(menu);
    }

    /**
     * Recommendations.js (9e46420~1, lines 34-72): price caps by tier, then
     * hide a dish only if a saved word, lower-cased and trimmed, equals one of
     * its tags lower-cased. So "PEANUTS" works, but "peanut allergy" and
     * "nuts" match nothing.
     */
    static Map<String, Collection<String>> recommendations(final List<Food> menu, final User customer) {
        List<Food> filtered = menu;
        final String cost = customer.getCostPreference();
        if (cost != null && !cost.equals("no-limit")) {
            final Integer cap = switch (cost.toLowerCase(Locale.ROOT)) {
                case "budget" -> 10;
                case "moderate" -> 20;
                case "premium" -> 35;
                default -> null;
            };
            if (cap != null) {
                filtered = filtered.stream().filter(f -> f.getPrice() <= cap).toList();
            }
        }
        final String saved = customer.getDietaryRestrictions();
        if (saved != null && !saved.isEmpty()) {
            final List<String> restrictions = words(saved.toLowerCase(Locale.ROOT));
            filtered = filtered.stream().filter(f -> !exactMatch(restrictions, f.getAllergies())).toList();
        }
        return shown(filtered);
    }

    /**
     * CalorieBudgetServiceImpl.getRecommendedFoodsFor (9bde2b8) returned every
     * dish with no allergy check; PersonalDiet.js (9bde2b8, lines 63-65 and
     * 174-180) split the saved restrictions on commas, upper-cased them and
     * used the same exact match as Recommendations.
     */
    static Map<String, Collection<String>> personalDiet(final List<Food> menu, final User customer) {
        final String saved = customer.getDietaryRestrictions();
        // upper-cased into the checkboxes, then lower-cased again for the match
        final List<String> restrictions = saved == null ? List.of()
                : words(saved).stream().map(w -> w.toLowerCase(Locale.ROOT)).toList();
        if (restrictions.isEmpty()) {
            return shown(menu);
        }
        return shown(menu.stream().filter(f -> !exactMatch(restrictions, f.getAllergies())).toList());
    }

    /**
     * pantryMatcher.js (9e46420~1, lines 5-30) with the restrictions
     * CreateOrder.js built (lines 23-26): split on commas, trimmed, upper-cased;
     * both sides then go through normalizeAllergen's alias table, and a recipe
     * is hidden if one of its normalized tags is in the set.
     */
    static Map<String, Collection<String>> pantry(final Map<String, List<String>> recipes, final User customer) {
        final String saved = customer.getDietaryRestrictions();
        final Set<String> restricted = (saved == null ? List.<String> of() : words(saved)).stream()
                .map(w -> normalizeAllergen(w.toUpperCase(Locale.ROOT))).collect(Collectors.toSet());
        final Map<String, Collection<String>> shown = new LinkedHashMap<>();
        recipes.forEach((id, tags) -> {
            if (tags.stream().noneMatch(tag -> restricted.contains(normalizeAllergen(tag)))) {
                shown.put(id, tags);
            }
        });
        return shown;
    }

    /**
     * ChatServiceImpl (9bde2b8, lines 64-81): for "what should I eat" it sent
     * {@code foodRepository.findAll()} to the model with no allergy check, and
     * the page showed a card for any dish the reply named. With a model that
     * names every dish, the customer sees the whole menu.
     */
    static Map<String, Collection<String>> assistant(final List<Food> menu) {
        return shown(menu);
    }

    // The old helpers

    /** {@code value.trim().toUpperCase()}, then the alias table. */
    static String normalizeAllergen(final String value) {
        final String normalized = value.trim().toUpperCase(Locale.ROOT);
        return switch (normalized) {
            case "DAIRY", "LACTOSE" -> "MILK";
            case "GLUTEN" -> "WHEAT";
            case "TREE NUTS" -> "TREE-NUTS";
            default -> normalized;
        };
    }

    /** {@code text.split(',').map(r => r.trim()).filter(r => r.length > 0)} */
    static List<String> words(final String text) {
        return Arrays.stream(text.split(",")).map(String::trim).filter(w -> !w.isEmpty()).toList();
    }

    /** True if any lower-cased restriction equals any lower-cased tag. */
    static boolean exactMatch(final List<String> lowerCaseRestrictions, final List<String> tags) {
        if (tags == null || tags.isEmpty()) {
            return false;
        }
        final List<String> lowerTags = tags.stream().map(t -> t.toLowerCase(Locale.ROOT)).toList();
        return lowerCaseRestrictions.stream().anyMatch(lowerTags::contains);
    }

    static Map<String, Collection<String>> shown(final List<Food> foods) {
        final Map<String, Collection<String>> shown = new LinkedHashMap<>();
        foods.forEach(f -> shown.put(String.valueOf(f.getId()), f.getAllergies() == null ? List.of()
                : f.getAllergies()));
        return shown;
    }
}
