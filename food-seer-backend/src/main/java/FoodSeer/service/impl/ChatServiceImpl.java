package FoodSeer.service.impl;

import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import FoodSeer.chat.ChatHistory;
import FoodSeer.chat.ChatModelClient;
import FoodSeer.chat.ChatPromptBuilder;
import FoodSeer.chat.ChatReplyParser;
import FoodSeer.chat.ChatReplyParser.ParsedReply;
import FoodSeer.chat.ChatSafetyFilter;
import FoodSeer.chat.ChatTurn;
import FoodSeer.dto.ChatFoodDto;
import FoodSeer.dto.ChatRequestDto;
import FoodSeer.dto.ChatResponseDto;
import FoodSeer.entity.Food;
import FoodSeer.entity.User;
import FoodSeer.repositories.FoodRepository;
import FoodSeer.service.ChatService;
import FoodSeer.service.MenuSafety;
import FoodSeer.service.UserService;

/**
 * The food assistant.
 *
 * Every question goes through the same steps:
 * <ol>
 * <li>Load the menu and the customer's saved restrictions and budget.</li>
 * <li>Show the model only in-stock dishes that are safe for those
 * restrictions, each with its id.</li>
 * <li>Send the system message, the last few turns, and the new question, and
 * ask for {"reply": ..., "foodIds": [..]}.</li>
 * <li>Parse the answer, falling back to text only if it is not valid JSON.</li>
 * <li>Check every suggested id again with {@link ChatSafetyFilter}, whatever
 * the model said, and tell the customer if anything was left out.</li>
 * </ol>
 */
@Service
public class ChatServiceImpl implements ChatService {

    /** Longest question accepted, in characters. */
    public static final int MAX_MESSAGE_LENGTH = 1000;

    /** Reply used when the model suggested dishes but wrote no text. */
    /** Shortest word of a dish name that counts as asking for that dish ("sushi", "salmon"). */
    static final int MIN_ASKED_WORD = 4;

    /** Most dish names an allergy note lists before "and N more". */
    static final int MAX_NOTE_NAMES = 3;

    /** Most allergens an allergy note names. */
    static final int MAX_NOTE_ALLERGENS = 3;

    static final String DEFAULT_SUGGESTION_REPLY = "Here's what I'd suggest.";

    /** Reply used when the model wrote nothing usable. */
    static final String EMPTY_REPLY = "Sorry, I didn't catch that. Could you ask again?";

    /** Replaces a reply that names a dish the customer is allergic to. */
    /** Shown under the allergy note when safe dishes are suggested instead. */
    static final String INSTEAD_REPLY = "Here are some safe options from the menu instead.";

    /** Shown under the allergy note when nothing safe was suggested. */
    static final String NOTHING_INSTEAD_REPLY = "I couldn't find a safe alternative on the menu right now. "
            + "Try asking for something else.";

    static final String UNSAFE_REPLY_WITH_OPTIONS = "Here are some options that fit your allergy list.";

    /** Replaces a reply that names a dish the customer is allergic to, when nothing safe is left. */
    static final String UNSAFE_REPLY_WITHOUT_OPTIONS = "I couldn't find a dish for that which is safe for your "
            + "allergy list. Try asking for something else, or browse all foods.";

    private static final Logger logger = LoggerFactory.getLogger(ChatServiceImpl.class);

    private final FoodRepository foodRepository;
    private final UserService userService;
    private final ChatModelClient chatModelClient;
    private final int historyTurns;
    private final boolean prefilterMenu;

    /**
     * Creates the service the application uses.
     *
     * @param foodRepository
     *            the menu
     * @param userService
     *            finds the signed-in customer
     * @param chatModelClient
     *            the chat model, Ollama in production
     * @param historyTurns
     *            how many earlier messages to send with each question
     *            (foodseer.chat.history-turns, default 6)
     */
    @Autowired
    public ChatServiceImpl(final FoodRepository foodRepository, final UserService userService,
            final ChatModelClient chatModelClient,
            @Value("${foodseer.chat.history-turns:" + ChatHistory.DEFAULT_MAX_TURNS + "}") final int historyTurns) {
        this(foodRepository, userService, chatModelClient, historyTurns, true);
    }

    /**
     * Creates the service, choosing whether unsafe dishes are hidden from the
     * model. The application always hides them; the live chat eval turns this
     * off to measure how often the model itself would suggest an unsafe dish.
     *
     * @param foodRepository
     *            the menu
     * @param userService
     *            finds the signed-in customer
     * @param chatModelClient
     *            the chat model
     * @param historyTurns
     *            how many earlier messages to send
     * @param prefilterMenu
     *            true to show the model only dishes that are safe for the
     *            customer
     */
    public ChatServiceImpl(final FoodRepository foodRepository, final UserService userService,
            final ChatModelClient chatModelClient, final int historyTurns, final boolean prefilterMenu) {
        this.foodRepository = foodRepository;
        this.userService = userService;
        this.chatModelClient = chatModelClient;
        this.historyTurns = historyTurns;
        this.prefilterMenu = prefilterMenu;
    }

    /**
     * {@inheritDoc}
     *
     * @throws IllegalArgumentException
     *             if the message is blank or too long, which the API reports
     *             as 400
     * @throws FoodSeer.exception.ChatUnavailableException
     *             if the model cannot answer, which the API reports as 503
     */
    @Override
    public ChatResponseDto sendMessage(final ChatRequestDto chatRequest) {
        final String message = chatRequest == null || chatRequest.getMessage() == null ? ""
                : chatRequest.getMessage().trim();
        if (message.isEmpty()) {
            throw new IllegalArgumentException("Please type a message for the assistant.");
        }
        if (message.length() > MAX_MESSAGE_LENGTH) {
            throw new IllegalArgumentException(
                    "Messages to the assistant can be at most " + MAX_MESSAGE_LENGTH + " characters.");
        }

        final User user = userService.getCurrentUser();
        final String restrictions = user == null ? null : user.getDietaryRestrictions();

        final List<Food> menu = foodRepository.findByActiveTrue();
        final List<Food> offered = new ArrayList<>();
        for (final Food food : menu) {
            if (MenuSafety.isInStock(food)
                    && (!prefilterMenu || MenuSafety.isSafeFor(food, restrictions))) {
                offered.add(food);
            }
        }

        final List<ChatTurn> conversation = new ArrayList<>();
        conversation.add(ChatTurn.system(ChatPromptBuilder.systemPrompt(offered, user, prefilterMenu)));
        conversation.addAll(ChatHistory.recent(chatRequest.getHistory(), historyTurns));
        conversation.add(ChatTurn.user(message));

        final ParsedReply parsed = ChatReplyParser.parse(chatModelClient.complete(conversation));
        final ChatSafetyFilter.Result result = ChatSafetyFilter.filter(parsed.foodIds(), menu, restrictions);

        if (!parsed.structured()) {
            logger.debug("Chat model answered without the requested JSON; showing its text only");
        }
        if (result.droppedCount() > 0) {
            logger.info("Chat post-filter removed {} of {} suggested dishes ({})", result.droppedCount(),
                    parsed.foodIds().size(), result.dropped());
        }

        final List<Food> unsafeForCustomer = new ArrayList<>();
        for (final Food food : menu) {
            if (!MenuSafety.isSafeFor(food, restrictions)) {
                unsafeForCustomer.add(food);
            }
        }

        final List<Food> safeForCustomer = new ArrayList<>(menu);
        safeForCustomer.removeAll(unsafeForCustomer);
        final List<Food> safeInStock = new ArrayList<>();
        for (final Food food : safeForCustomer) {
            if (MenuSafety.isInStock(food)) {
                safeInStock.add(food);
            }
        }

        // Only a JSON answer's text can steer the cards; free text never becomes cards.
        final List<Food> shown = cardsFor(parsed.structured() ? parsed.reply() : null, result.safeFoods(),
                safeInStock);
        final List<ChatFoodDto> cards = new ArrayList<>();
        for (final Food food : shown) {
            cards.add(ChatFoodDto.of(food));
        }

        // The customer asked for a dish their allergies rule out: say so in the server's words.
        final String allergyNote = explainRuledOut(message, unsafeForCustomer, safeForCustomer, restrictions);
        final String text = allergyNote == null ? replyText(parsed.reply(), shown, unsafeForCustomer)
                : shown.isEmpty() ? NOTHING_INSTEAD_REPLY : INSTEAD_REPLY;

        return new ChatResponseDto(text, cards, ChatSafetyFilter.noticeFor(result),
                prefilterMenu ? hiddenNames(unsafeForCustomer) : List.of(), allergyNote);
    }

    /**
     * Picks the cards. When the reply names dishes that are safe and in stock,
     * the cards are those dishes, in the order the reply names them, so the
     * text and the cards always agree even when a small model puts the wrong
     * ids in its answer. Otherwise the cards are the model's ids after the
     * safety filter. Either way every card is safe and in stock.
     *
     * @param reply
     *            the model's reply text
     * @param filtered
     *            the model's ids after the safety filter
     * @param safeInStock
     *            every dish this customer may be offered
     * @return at most {@link ChatSafetyFilter#MAX_SUGGESTIONS} dishes
     */
    static List<Food> cardsFor(final String reply, final List<Food> filtered, final List<Food> safeInStock) {
        if (reply == null || reply.isBlank()) {
            return filtered;
        }
        final TreeMap<Integer, Food> named = new TreeMap<>();
        for (final Food food : safeInStock) {
            final int at = firstMention(reply, food.getFoodName());
            if (at >= 0) {
                named.putIfAbsent(at, food);
            }
        }
        if (named.isEmpty()) {
            return filtered;
        }
        return new ArrayList<>(named.values()).subList(0, Math.min(ChatSafetyFilter.MAX_SUGGESTIONS, named.size()));
    }

    /**
     * Explains, in the server's words, why what the customer asked for was
     * left out: an allergen they named ("I want beef" when beef is on their
     * list) or a dish their allergies rule out ("i want sushi").
     *
     * @param message
     *            what the customer typed
     * @param unsafe
     *            menu dishes with an allergen on the customer's list
     * @param safe
     *            the other menu dishes
     * @param restrictions
     *            the customer's saved restrictions
     * @return the explanation, or null if the request touches nothing ruled out
     */
    public static String explainRuledOut(final String message, final List<Food> unsafe, final List<Food> safe,
            final String restrictions) {
        final List<String> sentences = new ArrayList<>();
        final List<String> allergens = askedForAllergens(message, unsafe, restrictions);
        final List<Food> covered = new ArrayList<>();
        if (!allergens.isEmpty()) {
            for (final Food dish : unsafe) {
                if (hasAnyTag(dish, allergens)) {
                    covered.add(dish);
                }
            }
            sentences.add(allergenNote(allergens, covered));
        }
        final List<Food> dishes = new ArrayList<>(askedForButUnsafe(message, unsafe, safe));
        dishes.removeAll(covered);
        if (!dishes.isEmpty()) {
            sentences.add(allergyNote(dishes, restrictions));
        }
        return sentences.isEmpty() ? null : String.join(" ", sentences);
    }

    /**
     * Finds the allergens on the customer's list that their message names
     * ("beef", "peanut butter", "tree nuts"), counting only allergens some
     * menu dish carries.
     *
     * @param message
     *            what the customer typed
     * @param unsafe
     *            menu dishes with an allergen on the customer's list
     * @param restrictions
     *            the customer's saved restrictions
     * @return the named allergens as the menu tags them, lower case, in menu order
     */
    public static List<String> askedForAllergens(final String message, final List<Food> unsafe,
            final String restrictions) {
        final LinkedHashSet<String> found = new LinkedHashSet<>();
        for (final Food dish : unsafe) {
            if (dish.getAllergies() == null) {
                continue;
            }
            for (final String tag : dish.getAllergies()) {
                if (tag == null || tag.isBlank()) {
                    continue;
                }
                final String term = tag.trim().toLowerCase(Locale.ROOT);
                if ((mentions(message, term) || mentions(message, term.replace('-', ' ')))
                        && !MenuSafety.tagsSafeFor(List.of(tag), restrictions)) {
                    found.add(term);
                }
            }
        }
        return new ArrayList<>(found);
    }

    /**
     * "Beef is on your allergy list, so I left out Burrito, Ribeye and Steak."
     *
     * @param allergens
     *            the allergens the customer named, lower case
     * @param dishes
     *            the menu dishes that carry them
     * @return the sentence
     */
    static String allergenNote(final List<String> allergens, final List<Food> dishes) {
        final List<String> shownTerms = allergens.subList(0, Math.min(MAX_NOTE_ALLERGENS, allergens.size()));
        final String terms = joinWords(shownTerms);
        final boolean plural = shownTerms.size() > 1 || looksPlural(shownTerms.get(0));
        final String sentence = Character.toUpperCase(terms.charAt(0)) + terms.substring(1)
                + (plural ? " are" : " is") + " on your allergy list, so I left out ";
        final List<String> names = new ArrayList<>();
        for (final Food dish : dishes) {
            names.add(titleCase(dish.getFoodName()));
        }
        if (names.isEmpty()) {
            return sentence + "every dish with " + (plural ? "them." : "it.");
        }
        final List<String> shownNames = names.size() > MAX_NOTE_NAMES
                ? List.of(String.join(", ", names.subList(0, MAX_NOTE_NAMES)),
                        (names.size() - MAX_NOTE_NAMES) + " more")
                : names;
        return sentence + joinWords(shownNames) + ".";
    }

    private static boolean hasAnyTag(final Food dish, final List<String> allergens) {
        if (dish.getAllergies() == null) {
            return false;
        }
        for (final String tag : dish.getAllergies()) {
            if (tag != null && allergens.contains(tag.trim().toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Finds the dishes the customer asked for that their allergies rule out:
     * dishes named in full ("salmon"), or by a word no safe dish shares
     * ("sushi" when every sushi dish has fish; not "salad" when a garden salad
     * is safe).
     *
     * @param message
     *            what the customer typed
     * @param unsafe
     *            menu dishes with an allergen on the customer's list
     * @param safe
     *            the other menu dishes
     * @return the matching unsafe dishes, in menu order
     */
    public static List<Food> askedForButUnsafe(final String message, final List<Food> unsafe, final List<Food> safe) {
        final List<Food> asked = new ArrayList<>();
        for (final Food dish : unsafe) {
            final String name = dish.getFoodName();
            if (name == null || name.isBlank()) {
                continue;
            }
            boolean matched = mentions(message, name);
            for (final String word : name.trim().split("\\s+")) {
                if (matched) {
                    break;
                }
                matched = word.length() >= MIN_ASKED_WORD && mentions(message, word)
                        && safe.stream().noneMatch(s -> s.getFoodName() != null && mentions(s.getFoodName(), word));
            }
            if (matched) {
                asked.add(dish);
            }
        }
        return asked;
    }

    /**
     * Explains, in the server's own words, why dishes the customer asked for
     * were left out: "Sushi Roll and Sushi Platter contain fish, which is on
     * your allergy list, so I left them out."
     *
     * @param dishes
     *            the dishes the customer asked for that are unsafe for them
     * @param restrictions
     *            the customer's saved restrictions
     * @return the sentence
     */
    public static String allergyNote(final List<Food> dishes, final String restrictions) {
        final List<String> names = new ArrayList<>();
        final LinkedHashSet<String> allergens = new LinkedHashSet<>();
        for (final Food dish : dishes) {
            names.add(titleCase(dish.getFoodName()));
            if (dish.getAllergies() != null) {
                for (final String tag : dish.getAllergies()) {
                    if (tag != null && !tag.isBlank()
                            && !MenuSafety.tagsSafeFor(List.of(tag), restrictions)) {
                        allergens.add(tag.trim().toLowerCase(Locale.ROOT));
                    }
                }
            }
        }
        final List<String> shownNames = names.size() > MAX_NOTE_NAMES
                ? List.of(String.join(", ", names.subList(0, MAX_NOTE_NAMES)),
                        (names.size() - MAX_NOTE_NAMES) + " more")
                : names;
        final boolean one = dishes.size() == 1 && !looksPlural(dishes.get(0).getFoodName());
        final List<String> tags = new ArrayList<>(allergens);
        final String what = tags.isEmpty() ? "something on your allergy list"
                : joinWords(tags.subList(0, Math.min(MAX_NOTE_ALLERGENS, tags.size())))
                        + (tags.size() == 1 ? ", which is" : ", which are") + " on your allergy list";
        return joinWords(shownNames) + (one ? " contains " : " contain ") + what + ", so I left "
                + (one ? "it" : "them") + " out.";
    }

    /** "Cookies" reads as plural ("Cookies contain"), "Hummus" and "Ribeye" don't. */
    private static boolean looksPlural(final String name) {
        final String n = name.trim().toLowerCase(Locale.ROOT);
        return n.endsWith("s") && !n.endsWith("ss") && !n.endsWith("us");
    }

    private static String joinWords(final List<String> words) {
        if (words.size() == 1) {
            return words.get(0);
        }
        return String.join(", ", words.subList(0, words.size() - 1)) + " and " + words.get(words.size() - 1);
    }

    private static String titleCase(final String name) {
        final StringBuilder out = new StringBuilder();
        boolean start = true;
        for (final char c : name.trim().toCharArray()) {
            out.append(start ? Character.toUpperCase(c) : Character.toLowerCase(c));
            start = !Character.isLetterOrDigit(c);
        }
        return out.toString();
    }

    /**
     * Names the dishes kept from the model because of the customer's
     * allergies, so the page can show what was hidden and why.
     *
     * @param unsafeForCustomer
     *            every active menu dish with an allergen on the customer's list
     * @return their names, sorted, without duplicates
     */
    static List<String> hiddenNames(final List<Food> unsafeForCustomer) {
        final TreeSet<String> names = new TreeSet<>();
        for (final Food food : unsafeForCustomer) {
            if (food.getFoodName() != null && !food.getFoodName().isBlank()) {
                names.add(food.getFoodName().trim());
            }
        }
        return List.copyOf(names);
    }

    /**
     * Picks the text to show. The model's reply is used as is, unless it is
     * empty or it names any menu dish the customer is allergic to. That covers
     * replies that are plain text instead of JSON too, so the text can never
     * recommend a dish the cards would have blocked.
     *
     * @param reply
     *            the model's reply text
     * @param cards
     *            the dishes that passed the safety filter
     * @param unsafeForCustomer
     *            every menu dish with an allergen on the customer's list
     * @return the text to show
     */
    static String replyText(final String reply, final List<Food> cards, final List<Food> unsafeForCustomer) {
        final boolean hasCards = !cards.isEmpty();
        if (reply == null || reply.isBlank()) {
            return hasCards ? DEFAULT_SUGGESTION_REPLY : EMPTY_REPLY;
        }
        for (final Food unsafe : unsafeForCustomer) {
            if (mentions(reply, unsafe.getFoodName())) {
                return hasCards ? UNSAFE_REPLY_WITH_OPTIONS : UNSAFE_REPLY_WITHOUT_OPTIONS;
            }
        }
        return reply;
    }

    /**
     * True if the text names the dish as a whole word or phrase, ignoring case
     * and a plural "s" ("cookie" names COOKIES).
     */
    public static boolean mentions(final String text, final String dishName) {
        return firstMention(text, dishName) >= 0;
    }

    /**
     * Where the text first names the dish, by the same rule as
     * {@link #mentions}.
     *
     * @return the index, or -1 if the text doesn't name it
     */
    static int firstMention(final String text, final String dishName) {
        if (text == null || dishName == null || dishName.isBlank()) {
            return -1;
        }
        final String name = dishName.trim().toLowerCase(Locale.ROOT);
        final String stem = name.endsWith("s") && name.length() > 3 ? name.substring(0, name.length() - 1) : name;
        final String pattern = "(?<![\\p{L}\\p{N}])" + Pattern.quote(stem) + "s?(?![\\p{L}\\p{N}])";
        final Matcher m = Pattern.compile(pattern).matcher(text.toLowerCase(Locale.ROOT));
        return m.find() ? m.start() : -1;
    }
}
