package FoodSeer.planner;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import FoodSeer.chat.ChatReplyParser;
import FoodSeer.chat.ChatTurn;
import FoodSeer.constant.MealType;

/**
 * Turns a customer's request in plain words ("cheaper, no fish, skip
 * breakfast") into plan settings, with the chat model doing only the reading.
 *
 * The model never picks dishes. It answers with a small JSON object of
 * settings; every field is checked here and anything unknown or out of range
 * is dropped and reported. The planner then builds the week from the safe,
 * in-stock menu as always, so even a model that ignores its instructions can
 * only make the plan cheaper, plainer or shorter, never unsafe. The model is
 * not told the customer's allergies: the dish list it sees is already
 * filtered.
 *
 * The same goes for the summary the model writes afterwards: it is used only
 * if every number in it is one the server gave it and it names no dish outside
 * the plan; otherwise the template summary stays.
 */
public final class PlanTweak {

    /** Longest request the assistant accepts. */
    public static final int MAX_MESSAGE_LENGTH = 500;

    /** Highest weekly cap the assistant may set, in dollars. */
    public static final int MAX_WEEKLY_CAP = 5000;

    /** Longest summary kept from the model. */
    static final int MAX_SUMMARY_LENGTH = 600;

    private static final int MAX_SUMMARY_SENTENCES = 3;

    private static final Set<String> FIELDS = Set.of("weeklyPriceCap", "avoidFoodIds", "preferFoodIds", "skipMeals",
            "maxRepeats");

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final Pattern NUMBER = Pattern.compile("\\d[\\d,]*(?:\\.\\d+)?");

    private PlanTweak() {
    }

    /**
     * What the model asked for, after checking.
     *
     * @param weeklyPriceCap
     *            the new cap, 0 to remove it, or null to keep it
     * @param avoidFoodIds
     *            every dish to avoid from now on (old and new), or null to keep
     * @param preferFoodIds
     *            every dish to prefer from now on (old and new), or null to keep
     * @param skipMeals
     *            the meals to skip from now on, or null to keep
     * @param maxRepeats
     *            1 or 2, or null to keep
     * @param applied
     *            what changed, in words, for the customer
     * @param ignored
     *            what the model asked for that was dropped, and why
     */
    public record Change(Integer weeklyPriceCap, Set<Long> avoidFoodIds, Set<Long> preferFoodIds,
            Set<String> skipMeals, Integer maxRepeats, List<String> applied, List<String> ignored) {

        /**
         * @return true if anything would change
         */
        public boolean changesAnything() {
            return !applied.isEmpty();
        }
    }

    /**
     * @return the JSON schema the model's answer should follow
     */
    public static ObjectNode schema() {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        final ObjectNode p = schema.putObject("properties");
        p.putObject("weeklyPriceCap").put("type", "integer");
        idArray(p.putObject("avoidFoodIds"));
        idArray(p.putObject("preferFoodIds"));
        final ObjectNode skip = p.putObject("skipMeals");
        skip.put("type", "array");
        final ArrayNode meals = skip.putObject("items").put("type", "string").putArray("enum");
        MealSlot.MEALS_IN_ORDER.forEach(meals::add);
        p.putObject("maxRepeats").put("type", "integer").putArray("enum").add(1).add(2);
        return schema;
    }

    private static void idArray(final ObjectNode node) {
        node.put("type", "array");
        node.putObject("items").put("type", "integer");
    }

    /**
     * Builds the conversation that asks the model to read the request.
     *
     * @param message
     *            what the customer typed
     * @param current
     *            the plan's settings now
     * @param dishes
     *            the dishes the customer can be planned (already safe and in
     *            stock); the only ids the model may use
     * @return the conversation
     */
    public static List<ChatTurn> prompt(final String message, final PlanConstraints current,
            final List<Dish> dishes) {
        final StringBuilder s = new StringBuilder();
        s.append("You change the settings of a customer's weekly meal plan at FoodSeer. ")
                .append("Read the customer's request and answer with one JSON object holding only the settings ")
                .append("they asked to change. Never pick meals yourself; the planner does that.\n\n")
                .append("Settings:\n")
                .append("- weeklyPriceCap: whole dollars for the week; 0 removes the cap.\n")
                .append("- avoidFoodIds: ids of dishes the customer does not want, from the list below.\n")
                .append("- preferFoodIds: ids of dishes the customer wants more of, from the list below.\n")
                .append("- skipMeals: the meals to leave out every day (BREAKFAST, LUNCH, DINNER); ")
                .append("[] plans every meal again.\n")
                .append("- maxRepeats: 1 if the customer wants more variety (each dish at most once a week), ")
                .append("2 otherwise.\n\n")
                .append("Current settings: ").append(describe(current)).append("\n\n")
                .append("Dishes (id: name, meals, price, calories):\n");
        for (final Dish d : dishes) {
            s.append(d.id()).append(": ").append(clean(d.name())).append(", ")
                    .append(d.mealTypes().isEmpty() ? "any meal"
                            : MealType.normalizeAll(d.mealTypes()).stream().map(m -> m.toLowerCase(Locale.ROOT))
                                    .collect(Collectors.joining("/")))
                    .append(", $").append(d.price()).append(", ").append(d.calories()).append(" kcal\n");
        }
        s.append("\nIf the request is not about these settings, answer {}.");
        return List.of(ChatTurn.system(s.toString()), ChatTurn.user(message));
    }

    private static String describe(final PlanConstraints c) {
        return c.dailyCalorieTarget() + " kcal a day; "
                + (c.weeklyPriceCap() == null ? "no weekly price cap" : "weekly price cap $" + c.weeklyPriceCap())
                + "; each dish at most " + (c.maxRepeats() == 1 ? "once" : "twice") + " a week"
                + (c.skipMeals().isEmpty() ? ""
                        : "; skipping " + MealType.normalizeAll(c.skipMeals()).stream()
                                .map(m -> m.toLowerCase(Locale.ROOT)).collect(Collectors.joining(" and ")))
                + (c.avoidFoodIds().isEmpty() ? "" : "; avoiding ids " + new TreeSet<>(c.avoidFoodIds()))
                + (c.preferFoodIds().isEmpty() ? "" : "; preferring ids " + new TreeSet<>(c.preferFoodIds()));
    }

    /**
     * Checks the model's answer and works out the new settings.
     *
     * @param raw
     *            what the model wrote
     * @param current
     *            the plan's settings now
     * @param dishes
     *            the dishes the model was shown; any other id is dropped
     * @return the checked change
     */
    public static Change parse(final String raw, final PlanConstraints current, final List<Dish> dishes) {
        final List<String> applied = new ArrayList<>();
        final List<String> ignored = new ArrayList<>();
        final JsonNode object = raw == null ? null : ChatReplyParser.findJsonObject(raw.trim());
        if (object == null) {
            ignored.add("The assistant's answer wasn't a plan change, so nothing changed.");
            return new Change(null, null, null, null, null, applied, ignored);
        }
        final Map<Long, Dish> shown = new LinkedHashMap<>();
        dishes.forEach(d -> shown.put(d.id(), d));

        for (final Iterator<String> names = object.fieldNames(); names.hasNext();) {
            final String name = names.next();
            if (!FIELDS.contains(name)) {
                ignored.add("Ignored the unknown setting \"" + fieldLabel(name) + "\".");
            }
        }

        final Integer cap = readCap(object.get("weeklyPriceCap"), current, applied, ignored);

        Set<Long> avoid = null;
        final List<Long> newAvoid = readIds(object.get("avoidFoodIds"), "avoidFoodIds", shown, ignored);
        if (newAvoid != null) {
            newAvoid.removeAll(current.avoidFoodIds());
            if (!newAvoid.isEmpty()) {
                avoid = new LinkedHashSet<>(current.avoidFoodIds());
                avoid.addAll(newAvoid);
                applied.add("Avoiding " + names(newAvoid, shown) + ".");
            }
        }
        final Set<Long> avoidNow = avoid != null ? avoid : current.avoidFoodIds();

        Set<Long> prefer = null;
        final List<Long> newPrefer = readIds(object.get("preferFoodIds"), "preferFoodIds", shown, ignored);
        if (newPrefer != null) {
            if (newPrefer.removeIf(avoidNow::contains)) {
                ignored.add("Didn't prefer a dish you're avoiding.");
            }
            newPrefer.removeAll(current.preferFoodIds());
            if (!newPrefer.isEmpty()) {
                prefer = new LinkedHashSet<>(current.preferFoodIds());
                prefer.addAll(newPrefer);
                applied.add("Favoring " + names(newPrefer, shown) + ".");
            }
        }
        if (avoid != null && prefer == null && current.preferFoodIds().stream().anyMatch(avoid::contains)) {
            prefer = new LinkedHashSet<>(current.preferFoodIds());
        }
        if (prefer != null) {
            prefer.removeAll(avoidNow);
        }

        final Set<String> skip = readSkip(object.get("skipMeals"), current, applied, ignored);
        final Integer repeats = readRepeats(object.get("maxRepeats"), current, applied, ignored);
        return new Change(cap, avoid, prefer, skip, repeats, List.copyOf(applied), List.copyOf(ignored));
    }

    private static Integer readCap(final JsonNode node, final PlanConstraints current, final List<String> applied,
            final List<String> ignored) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (!node.isIntegralNumber() || node.asLong() < 0 || node.asLong() > MAX_WEEKLY_CAP) {
            ignored.add("Ignored a weekly price cap that isn't a whole number of dollars from 0 to $"
                    + MAX_WEEKLY_CAP + ".");
            return null;
        }
        final int cap = node.asInt();
        if (cap == 0) {
            if (current.weeklyPriceCap() == null) {
                return null;
            }
            applied.add("Removed the weekly price cap.");
            return 0;
        }
        if (current.weeklyPriceCap() != null && current.weeklyPriceCap() == cap) {
            return null;
        }
        applied.add("Set the weekly price cap to $" + cap + ".");
        return cap;
    }

    private static List<Long> readIds(final JsonNode node, final String field, final Map<Long, Dish> shown,
            final List<String> ignored) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (!node.isArray()) {
            ignored.add("Ignored " + field + " because it wasn't a list of dish ids.");
            return null;
        }
        final List<Long> ids = new ArrayList<>();
        int unknown = 0;
        for (final JsonNode item : node) {
            if (item.isIntegralNumber() && shown.containsKey(item.asLong())) {
                if (!ids.contains(item.asLong())) {
                    ids.add(item.asLong());
                }
            } else {
                unknown++;
            }
        }
        if (unknown > 0) {
            ignored.add("Ignored " + unknown + (unknown == 1 ? " dish" : " dishes") + " in " + field
                    + " that " + (unknown == 1 ? "isn't" : "aren't") + " on your safe, in-stock menu.");
        }
        return ids;
    }

    private static Set<String> readSkip(final JsonNode node, final PlanConstraints current,
            final List<String> applied, final List<String> ignored) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (!node.isArray()) {
            ignored.add("Ignored skipMeals because it wasn't a list of meals.");
            return null;
        }
        final Set<String> skip = new LinkedHashSet<>();
        for (final JsonNode item : node) {
            final String meal = item.isTextual() ? item.asText().trim().toUpperCase(Locale.ROOT) : "";
            if (MealType.isValid(meal)) {
                skip.add(meal);
            } else {
                ignored.add("Ignored a meal to skip that isn't breakfast, lunch or dinner.");
            }
        }
        if (skip.containsAll(MealSlot.MEALS_IN_ORDER)) {
            ignored.add("Didn't skip every meal: a plan needs at least one meal a day.");
            return null;
        }
        if (skip.equals(current.skipMeals())) {
            return null;
        }
        applied.add(skip.isEmpty() ? "Planning every meal again."
                : "Skipping " + MealType.normalizeAll(skip).stream().map(m -> m.toLowerCase(Locale.ROOT))
                        .collect(Collectors.joining(" and ")) + ".");
        return skip;
    }

    private static Integer readRepeats(final JsonNode node, final PlanConstraints current,
            final List<String> applied, final List<String> ignored) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (!node.isIntegralNumber() || node.asLong() < 1 || node.asLong() > PlanConstraints.MAX_REPEATS) {
            ignored.add("Ignored maxRepeats because a dish can repeat only 1 or 2 times a week.");
            return null;
        }
        final int repeats = node.asInt();
        if (repeats == current.maxRepeats()) {
            return null;
        }
        applied.add(repeats == 1 ? "Each dish now appears at most once a week."
                : "A dish may now appear twice a week.");
        return repeats;
    }

    private static String names(final Collection<Long> ids, final Map<Long, Dish> shown) {
        final List<String> names = ids.stream().map(id -> PlanSummary.titleCase(shown.get(id).name()))
                .collect(Collectors.toList());
        if (names.size() == 1) {
            return names.get(0);
        }
        return String.join(", ", names.subList(0, names.size() - 1)) + " and " + names.get(names.size() - 1);
    }

    /** Keeps a made-up field name short and printable before echoing it back. */
    private static String fieldLabel(final String name) {
        final String clean = name.replaceAll("[^A-Za-z0-9_]", "");
        return clean.isEmpty() ? "?" : clean.length() > 30 ? clean.substring(0, 30) : clean;
    }

    private static String clean(final String text) {
        return text == null ? "" : text.replaceAll("[\\r\\n]+", " ").trim();
    }

    // Summary

    /**
     * A summary request and the numbers the answer may use.
     *
     * @param prompt
     *            the conversation
     * @param allowedNumbers
     *            every number the summary may mention
     * @param planDishNames
     *            the dishes in the plan, upper case
     */
    public record SummaryRequest(List<ChatTurn> prompt, Set<Long> allowedNumbers, Set<String> planDishNames) {
    }

    /**
     * @return the JSON schema for the summary answer
     */
    public static ObjectNode summarySchema() {
        final ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        schema.putObject("properties").putObject("summary").put("type", "string");
        schema.putArray("required").add("summary");
        return schema;
    }

    /**
     * Builds the request for a two-to-three sentence summary of a planned
     * week, from facts the server worked out.
     *
     * @param report
     *            the week's report
     * @param planDishNames
     *            the names of the dishes in the plan
     * @param applied
     *            what the customer's request changed
     * @return the request
     */
    public static SummaryRequest summaryRequest(final PlanEvaluator.Report report,
            final Collection<String> planDishNames, final List<String> applied) {
        final int days = report.days().size();
        final int target = days == 0 ? 0 : report.days().get(0).target();
        final long total = report.days().stream().mapToLong(PlanEvaluator.DayReport::calories).sum();
        final long average = days == 0 ? 0 : Math.round(total / (double) days);
        final long onTarget = report.days().stream().filter(d -> d.status() == PlanEvaluator.DayStatus.GREEN)
                .count();

        final Set<Long> allowed = new LinkedHashSet<>(List.of((long) target, average, onTarget, (long) days, 10L,
                (long) report.weeklyCost()));
        if (report.weeklyPriceCap() != null) {
            allowed.add((long) report.weeklyPriceCap());
        }
        applied.forEach(a -> allowed.addAll(numbers(a)));

        final Set<String> names = planDishNames.stream().map(n -> n.toUpperCase(Locale.ROOT))
                .collect(Collectors.toCollection(TreeSet::new));
        final StringBuilder facts = new StringBuilder();
        facts.append("Daily target: ").append(target).append(" kcal\n")
                .append("Average planned: ").append(average).append(" kcal a day\n")
                .append("Days within 10% of the target: ").append(onTarget).append(" of ").append(days).append('\n')
                .append("Week's cost: $").append(report.weeklyCost()).append('\n')
                .append("Weekly price cap: ")
                .append(report.weeklyPriceCap() == null ? "none" : "$" + report.weeklyPriceCap()).append('\n')
                .append("Changes the customer asked for: ")
                .append(applied.isEmpty() ? "none" : String.join(" ", applied)).append('\n')
                .append("Dishes in the plan: ")
                .append(names.stream().map(PlanSummary::titleCase).collect(Collectors.joining(", ")));
        final String system = "Write a friendly two or three sentence summary of a customer's weekly meal plan, "
                + "using only the facts given. Mention no other numbers and no dishes outside the list. "
                + "Answer as JSON: {\"summary\": \"...\"}.";
        return new SummaryRequest(List.of(ChatTurn.system(system), ChatTurn.user(facts.toString())),
                Set.copyOf(allowed), Set.copyOf(names));
    }

    /**
     * Checks a summary the model wrote.
     *
     * @param raw
     *            what the model wrote
     * @param request
     *            the request it answered
     * @param menuDishNames
     *            every dish name on the menu, so a dish outside the plan
     *            (including one unsafe for this customer) is caught
     * @return the summary, or null if it breaks a rule and the template should
     *         be used
     */
    public static String checkSummary(final String raw, final SummaryRequest request,
            final Collection<String> menuDishNames) {
        final JsonNode object = raw == null ? null : ChatReplyParser.findJsonObject(raw.trim());
        final JsonNode node = object == null ? null : object.get("summary");
        if (node == null || !node.isTextual()) {
            return null;
        }
        final String text = node.asText().replaceAll("\\s+", " ").trim();
        if (text.length() < 20 || text.length() > MAX_SUMMARY_LENGTH || text.contains("<") || text.contains("`")
                || text.toLowerCase(Locale.ROOT).contains("http")) {
            return null;
        }
        if (text.split("(?<=[.!?])\\s+").length > MAX_SUMMARY_SENTENCES) {
            return null;
        }
        if (!request.allowedNumbers().containsAll(numbers(text))) {
            return null;
        }
        final String upper = text.toUpperCase(Locale.ROOT);
        for (final String dish : menuDishNames) {
            final String name = dish.toUpperCase(Locale.ROOT);
            if (!request.planDishNames().contains(name)
                    && Pattern.compile("\\b" + Pattern.quote(name) + "\\b").matcher(upper).find()) {
                return null;
            }
        }
        return text;
    }

    private static Set<Long> numbers(final String text) {
        final Set<Long> found = new LinkedHashSet<>();
        final Matcher m = NUMBER.matcher(text);
        while (m.find()) {
            final String digits = m.group().replace(",", "");
            if (digits.contains(".")) {
                // "2.5" is not a number the server gave; -1 is never allowed.
                found.add(-1L);
            } else if (digits.length() > 12) {
                found.add(-1L);
            } else {
                found.add(Long.parseLong(digits));
            }
        }
        return found;
    }
}
