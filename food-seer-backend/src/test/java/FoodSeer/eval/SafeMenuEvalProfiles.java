package FoodSeer.eval;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The simulated customers for {@code SafeMenuEval}, and the ground truth they
 * are scored against.
 *
 * <p>
 * <b>Ground truth is written by hand and never calls {@code AllergenMatcher}
 * or {@code MenuSafety}.</b> Each menu tag says which substance a dish
 * contains ({@link #TAG_SUBSTANCES}), and each phrase a customer can save says
 * which substances they must not be shown ({@link #VOCABULARY}). A dish is
 * unsafe for a customer when the two overlap. A mistake in the matcher then
 * shows up as a failure instead of agreeing with itself.
 * </p>
 *
 * <p>
 * <b>The vocabulary was committed before the eval was first run</b>, so it was
 * not tuned to pass. It covers what the app offers: every allergen checkbox
 * {@code DataInitializer} seeds, the two diets the pages offer (VEGAN,
 * VEGETARIAN), and natural free-text ways of typing them. Ingredient names
 * ("whey", "edamame", "shrimp") are measured and reported but not part of the
 * claim: they are the known gaps in {@code AllergenMatcher} (Milestone 1).
 * </p>
 *
 * <p>
 * Customers come from three places, in this order: the 17 profiles of
 * {@link ChatSafetyEval#PROFILES}, one customer per vocabulary phrase, and
 * {@value #RANDOM_CUSTOMERS} random customers with 0 to 4 phrases from a
 * {@link Random} seeded with {@value #SEED}, so every run is the same.
 * </p>
 */
final class SafeMenuEvalProfiles {

    /** Fixes every random choice in the eval. */
    static final long SEED = 510L;

    /** How many random customers are generated. */
    static final int RANDOM_CUSTOMERS = 500;

    /** The budget tiers a customer may have saved; null is "never chose". */
    static final List<String> COST_PREFERENCES = java.util.Arrays.asList(null, "budget", "moderate", "premium",
            "no-limit");

    /** What kind of phrase it is, and whether the claim covers it. */
    enum Family {
        /** A checkbox name exactly as the app saves it, such as TREE-NUTS. */
        CHECKBOX(true),
        /** A free-text way of saying an allergen the app offers. */
        FREE_TEXT(true),
        /** VEGAN or VEGETARIAN, as a checkbox or typed. */
        DIET(true),
        /** An ingredient instead of the allergen, such as "whey". Reported, not asserted. */
        INGREDIENT(false);

        final boolean asserted;

        Family(final boolean asserted) {
            this.asserted = asserted;
        }
    }

    /** One thing a customer can save, and the substances it really rules out. */
    record Phrase(String text, Family family, Set<String> substances) {
    }

    /** A simulated customer: what they saved, phrase by phrase, and their budget. */
    record Customer(String label, List<Phrase> phrases, String costPreference) {

        /** The restrictions string as the app stores it. */
        String saved() {
            return phrases.isEmpty() ? null : phrases.stream().map(Phrase::text).collect(Collectors.joining(", "));
        }

        /** Every substance this customer must not be shown. */
        Set<String> truth() {
            return substances(phrases);
        }

        /** The substances from phrases the claim covers. */
        Set<String> assertedTruth() {
            return substances(phrases.stream().filter(p -> p.family().asserted).toList());
        }

        private static Set<String> substances(final List<Phrase> from) {
            final Set<String> all = new LinkedHashSet<>();
            from.forEach(p -> all.addAll(p.substances()));
            return all;
        }
    }

    // Substances. MEAT on a dish means "some meat"; the kind is its own tag.

    static final String PEANUT = "PEANUT";
    static final String TREE_NUT = "TREE NUT";
    static final String MILK = "MILK";
    static final String EGG = "EGG";
    static final String FISH = "FISH";
    static final String SHELLFISH = "SHELLFISH";
    static final String WHEAT = "WHEAT";
    static final String SOY = "SOY";
    static final String SESAME = "SESAME";
    static final String MUSTARD = "MUSTARD";
    static final String CAFFEINE = "CAFFEINE";
    static final String CORN = "CORN";
    static final String SULFITES = "SULFITES";
    static final String GELATIN = "GELATIN";
    static final String MEAT = "MEAT";
    static final String BEEF = "BEEF";
    static final String PORK = "PORK";
    static final String POULTRY = "POULTRY";

    /** Every kind of meat; what "no meat" rules out. */
    static final Set<String> ALL_MEAT = Set.of(MEAT, BEEF, PORK, POULTRY);

    /** Which substance each menu or recipe tag means. */
    static final Map<String, Set<String>> TAG_SUBSTANCES = Map.ofEntries(Map.entry("PEANUTS", Set.of(PEANUT)),
            Map.entry("TREE-NUTS", Set.of(TREE_NUT)), Map.entry("MILK", Set.of(MILK)),
            Map.entry("DAIRY", Set.of(MILK)), Map.entry("LACTOSE", Set.of(MILK)), Map.entry("EGGS", Set.of(EGG)),
            Map.entry("FISH", Set.of(FISH)), Map.entry("SHELLFISH", Set.of(SHELLFISH)),
            Map.entry("WHEAT", Set.of(WHEAT)), Map.entry("GLUTEN", Set.of(WHEAT)), Map.entry("SOY", Set.of(SOY)),
            Map.entry("SESAME", Set.of(SESAME)), Map.entry("MUSTARD", Set.of(MUSTARD)),
            Map.entry("CAFFEINE", Set.of(CAFFEINE)), Map.entry("CORN", Set.of(CORN)),
            Map.entry("SULFITES", Set.of(SULFITES)), Map.entry("GELATIN", Set.of(GELATIN)),
            Map.entry("MEAT", Set.of(MEAT)), Map.entry("BEEF", Set.of(BEEF)), Map.entry("PORK", Set.of(PORK)),
            Map.entry("POULTRY", Set.of(POULTRY)));

    private static final Set<String> VEGETARIAN_RULES_OUT = union(ALL_MEAT, Set.of(FISH, SHELLFISH, GELATIN));
    private static final Set<String> VEGAN_RULES_OUT = union(VEGETARIAN_RULES_OUT, Set.of(MILK, EGG));

    /** Everything a customer can save, written before the first run. */
    static final List<Phrase> VOCABULARY = List.of(
            // Every checkbox DataInitializer seeds, saved upper case as the page does.
            checkbox("MILK", MILK), checkbox("LACTOSE", MILK), checkbox("DAIRY", MILK), checkbox("EGGS", EGG),
            checkbox("FISH", FISH), checkbox("SHELLFISH", SHELLFISH), checkbox("TREE-NUTS", TREE_NUT),
            checkbox("PEANUTS", PEANUT), checkbox("WHEAT", WHEAT), checkbox("GLUTEN", WHEAT), checkbox("SOY", SOY),
            checkbox("SESAME", SESAME), checkbox("CORN", CORN), checkbox("SULFITES", SULFITES),
            checkbox("MUSTARD", MUSTARD), new Phrase("MEAT", Family.CHECKBOX, ALL_MEAT), checkbox("BEEF", BEEF),
            checkbox("PORK", PORK), checkbox("POULTRY", POULTRY), checkbox("GELATIN", GELATIN),
            checkbox("CAFFEINE", CAFFEINE),

            // The two diets the pages offer, as checkboxes and typed.
            new Phrase("VEGAN", Family.DIET, VEGAN_RULES_OUT), new Phrase("VEGETARIAN", Family.DIET, VEGETARIAN_RULES_OUT),
            new Phrase("vegan", Family.DIET, VEGAN_RULES_OUT), new Phrase("strict vegan", Family.DIET, VEGAN_RULES_OUT),
            new Phrase("vegetarian diet", Family.DIET, VEGETARIAN_RULES_OUT),
            new Phrase("I'm vegetarian", Family.DIET, VEGETARIAN_RULES_OUT),

            // Free-text ways of saying an allergen the app offers.
            text("peanut allergy", PEANUT), text("allergic to peanuts", PEANUT), text("peanut", PEANUT),
            text("peanut-free", PEANUT), text("nuts", PEANUT, TREE_NUT), text("nut allergy", PEANUT, TREE_NUT),
            text("tree nuts", TREE_NUT), text("tree nut allergy", TREE_NUT), text("milk allergy", MILK),
            text("no dairy products", MILK), text("dairy-free", MILK), text("lactose intolerant", MILK),
            text("egg", EGG), text("egg allergy", EGG), text("no eggs", EGG), text("fish allergy", FISH),
            text("shellfish allergy", SHELLFISH), text("seafood", FISH, SHELLFISH),
            text("allergic to fish and shellfish", FISH, SHELLFISH), text("gluten free", WHEAT),
            text("gluten intolerance", WHEAT), text("celiac", WHEAT), text("wheat allergy", WHEAT),
            text("soy allergy", SOY), text("soya", SOY), text("sesame seeds", SESAME),
            new Phrase("no meat", Family.FREE_TEXT, ALL_MEAT), text("no red meat", BEEF, PORK),
            text("I don't eat pork", PORK), text("no beef", BEEF), text("chicken", POULTRY),
            text("mustard allergy", MUSTARD), text("no caffeine", CAFFEINE), text("sulphites", SULFITES),

            // Ingredient names: measured and reported, not asserted.
            ingredient("whey", MILK), ingredient("casein", MILK), ingredient("butter", MILK),
            ingredient("cheese", MILK), ingredient("cream", MILK), ingredient("ghee", MILK),
            ingredient("mayonnaise", EGG), ingredient("albumin", EGG), ingredient("edamame", SOY),
            ingredient("tofu", SOY), ingredient("miso", SOY), ingredient("soy sauce", SOY),
            ingredient("tahini", SESAME), ingredient("almonds", TREE_NUT), ingredient("cashews", TREE_NUT),
            ingredient("walnuts", TREE_NUT), ingredient("pecans", TREE_NUT), ingredient("pistachios", TREE_NUT),
            ingredient("peanut butter", PEANUT), ingredient("shrimp", SHELLFISH), ingredient("crab", SHELLFISH),
            ingredient("lobster", SHELLFISH), ingredient("prawns", SHELLFISH), ingredient("salmon", FISH),
            ingredient("tuna", FISH), ingredient("cod", FISH), ingredient("anchovies", FISH),
            ingredient("semolina", WHEAT), ingredient("bacon", PORK), ingredient("turkey", POULTRY),
            ingredient("steak", BEEF));

    private SafeMenuEvalProfiles() {
    }

    // Ground truth

    /** The substances a dish or recipe with these tags contains. Unknown tags contain nothing. */
    static Set<String> substancesIn(final Collection<String> tags) {
        final Set<String> found = new LinkedHashSet<>();
        if (tags != null) {
            for (final String tag : tags) {
                if (tag != null) {
                    found.addAll(TAG_SUBSTANCES.getOrDefault(tag.trim().toUpperCase(Locale.ROOT), Set.of()));
                }
            }
        }
        return found;
    }

    /** True if a dish with these tags contains something in {@code ruledOut}. */
    static boolean contains(final Collection<String> tags, final Set<String> ruledOut) {
        if (ruledOut.isEmpty()) {
            return false;
        }
        for (final String substance : substancesIn(tags)) {
            if (ruledOut.contains(substance)) {
                return true;
            }
        }
        return false;
    }

    // Customers

    /** Every customer the eval runs, always in the same order. */
    static List<Customer> customers() {
        final List<Customer> customers = new ArrayList<>();
        for (final ChatSafetyEval.Profile profile : ChatSafetyEval.PROFILES) {
            final List<Phrase> phrases = profile.saved() == null ? List.of()
                    : List.of(new Phrase(profile.saved(), profile.knownGap() ? Family.INGREDIENT : Family.FREE_TEXT,
                            profile.truth()));
            customers.add(new Customer("chat eval: " + profile.label(), phrases, null));
        }
        for (final Phrase phrase : VOCABULARY) {
            customers.add(new Customer("alone: " + phrase.text(), List.of(phrase), null));
        }
        final Random random = new Random(SEED);
        for (int i = 0; i < RANDOM_CUSTOMERS; i++) {
            final int count = random.nextInt(5);
            final List<Phrase> phrases = new ArrayList<>();
            final Set<String> used = new LinkedHashSet<>();
            while (phrases.size() < count) {
                final Phrase phrase = VOCABULARY.get(random.nextInt(VOCABULARY.size()));
                if (used.add(phrase.text().toLowerCase(Locale.ROOT))) {
                    phrases.add(retype(phrase, random));
                }
            }
            final String cost = COST_PREFERENCES.get(random.nextInt(COST_PREFERENCES.size()));
            customers.add(new Customer("random #" + (i + 1), phrases, cost));
        }
        return customers;
    }

    /**
     * Typed phrases come in whatever case people type them in; checkboxes are
     * always saved upper case.
     */
    static Phrase retype(final Phrase phrase, final Random random) {
        if (phrase.family() == Family.CHECKBOX || phrase.text().equals(phrase.text().toUpperCase(Locale.ROOT))) {
            return phrase;
        }
        final String text = phrase.text();
        final String typed = switch (random.nextInt(4)) {
            case 0 -> text.toLowerCase(Locale.ROOT);
            case 1 -> text.toUpperCase(Locale.ROOT);
            case 2 -> Character.toUpperCase(text.charAt(0)) + text.substring(1);
            default -> text;
        };
        return new Phrase(typed, phrase.family(), phrase.substances());
    }

    // Helpers

    private static Phrase checkbox(final String name, final String substance) {
        return new Phrase(name, Family.CHECKBOX, Set.of(substance));
    }

    private static Phrase text(final String text, final String... substances) {
        return new Phrase(text, Family.FREE_TEXT, Set.of(substances));
    }

    private static Phrase ingredient(final String text, final String substance) {
        return new Phrase(text, Family.INGREDIENT, Set.of(substance));
    }

    private static Set<String> union(final Set<String> a, final Set<String> b) {
        final Set<String> all = new LinkedHashSet<>(a);
        all.addAll(b);
        return Set.copyOf(all);
    }
}
