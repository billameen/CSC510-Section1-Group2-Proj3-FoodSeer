package FoodSeer.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import FoodSeer.chat.ChatModelClient;
import FoodSeer.chat.ChatTurn;
import FoodSeer.dto.ChatFoodDto;
import FoodSeer.dto.ChatRequestDto;
import FoodSeer.dto.ChatResponseDto;
import FoodSeer.dto.ChatTurnDto;
import FoodSeer.entity.Food;
import FoodSeer.entity.User;
import FoodSeer.exception.ChatUnavailableException;
import FoodSeer.repositories.FoodRepository;
import FoodSeer.service.impl.ChatServiceImpl;

class ChatServiceImplTest {

    private static final Food SALAD = food(1, "GARDEN SALAD", 5, 8);
    private static final Food COOKIES = food(2, "COOKIES", 5, 4, "MILK", "EGGS", "PEANUTS");
    private static final Food TEA = food(3, "TEA", 5, 2, "CAFFEINE");
    private static final Food STEAK = food(4, "STEAK", 5, 25, "MEAT", "BEEF");
    private static final Food SALMON = food(5, "SALMON", 0, 18, "FISH");

    private FoodRepository foodRepository;
    private UserService userService;
    private ChatModelClient model;
    private ChatServiceImpl chatService;

    private static Food food(final long id, final String name, final int stock, final int price,
            final String... tags) {
        final Food food = new Food(name, stock, price, new ArrayList<>(Arrays.asList(tags)));
        food.setId(id);
        return food;
    }

    @BeforeEach
    void setUp() {
        foodRepository = mock(FoodRepository.class);
        userService = mock(UserService.class);
        model = mock(ChatModelClient.class);
        when(foodRepository.findByActiveTrue()).thenReturn(List.of(SALAD, COOKIES, TEA, STEAK, SALMON));
        signedInWith("PEANUTS");
        chatService = new ChatServiceImpl(foodRepository, userService, model, 6);
    }

    private void signedInWith(final String restrictions) {
        when(userService.getCurrentUser())
                .thenReturn(User.builder().username("sam").dietaryRestrictions(restrictions).build());
    }

    private void modelAnswers(final String raw) {
        when(model.complete(anyList())).thenReturn(raw);
    }

    @SuppressWarnings("unchecked")
    private List<ChatTurn> sentConversation() {
        final ArgumentCaptor<List<ChatTurn>> sent = ArgumentCaptor.forClass(List.class);
        verify(model).complete(sent.capture());
        return sent.getValue();
    }

    private static List<Long> cardIds(final ChatResponseDto response) {
        return response.getFoods().stream().map(ChatFoodDto::getId).toList();
    }

    @Test
    void aGreetingGetsTextAndNoCards() {
        modelAnswers("{\"reply\": \"Hi! What are you in the mood for?\", \"foodIds\": []}");

        final ChatResponseDto response = chatService.sendMessage(new ChatRequestDto("hello"));

        assertEquals("Hi! What are you in the mood for?", response.getMessage());
        assertTrue(response.getFoods().isEmpty());
        assertNull(response.getNotice());
    }

    @Test
    void theModelAlwaysSeesTheMenuWithoutATriggerPhrase() {
        modelAnswers("{\"reply\": \"ok\", \"foodIds\": []}");

        chatService.sendMessage(new ChatRequestDto("I'm hungry, any ideas?"));

        final String system = sentConversation().get(0).content();
        assertEquals(ChatTurn.SYSTEM, sentConversation().get(0).role());
        assertTrue(system.contains("1 | GARDEN SALAD | $8"), system);
        assertTrue(system.contains("4 | STEAK | $25"), system);
    }

    @Test
    void theModelOnlySeesInStockDishesThatAreSafeForTheCustomer() {
        modelAnswers("{\"reply\": \"ok\", \"foodIds\": []}");

        chatService.sendMessage(new ChatRequestDto("what should I eat?"));

        final String system = sentConversation().get(0).content();
        assertFalse(system.contains("COOKIES"), "peanut dish shown to a peanut-allergic customer");
        assertFalse(system.contains("SALMON"), "out-of-stock dish shown");
        assertTrue(system.contains("Customer allergies and dietary restrictions: PEANUTS"));
    }

    @Test
    void theResponseNamesTheDishesHiddenForTheCustomersAllergies() {
        signedInWith("PEANUTS, FISH");
        modelAnswers("{\"reply\": \"Try the salad.\", \"foodIds\": [1]}");

        final ChatResponseDto response = chatService.sendMessage(new ChatRequestDto("what should I eat?"));

        assertEquals(List.of("COOKIES", "SALMON"), response.getHiddenForAllergies(),
                "every dish with one of the customer's allergens, sorted, in stock or not");
        assertNull(response.getNotice(), "nothing was dropped after the model answered");
    }

    @Test
    void nothingIsListedAsHiddenWithoutAllergiesOrWithoutPrefiltering() {
        signedInWith(null);
        modelAnswers("{\"reply\": \"Anything goes.\", \"foodIds\": []}");
        assertEquals(List.of(), chatService.sendMessage(new ChatRequestDto("hi")).getHiddenForAllergies());

        signedInWith("PEANUTS");
        chatService = new ChatServiceImpl(foodRepository, userService, model, 6, false);
        assertEquals(List.of(), chatService.sendMessage(new ChatRequestDto("hi")).getHiddenForAllergies(),
                "the model saw every dish, so nothing was hidden");
    }

    @Test
    void askingForADishTheAllergiesRuleOutGetsTheServersExplanation() {
        signedInWith("FISH");
        modelAnswers("{\"reply\": \"Sounds delicious! How about a Veggie Wrap?\", \"foodIds\": [1]}");

        final ChatResponseDto response = chatService.sendMessage(new ChatRequestDto("i want salmon"));

        assertEquals("Salmon contains fish, which is on your allergy list, so I left it out.",
                response.getAllergyNote());
        assertEquals("Here are some safe options from the menu instead.", response.getMessage());
        assertEquals(List.of(1L), cardIds(response));
    }

    @Test
    void aWordOnlyUnsafeDishesShareCountsAsAskingForThem() {
        final Food roll = food(6, "SUSHI ROLL", 5, 13, "FISH", "SOY");
        final Food platter = food(7, "SUSHI PLATTER", 5, 32, "FISH", "SHELLFISH");
        final Food greens = food(8, "GARDEN GREENS", 5, 9);
        final Food caesar = food(9, "CAESAR GREENS", 5, 11, "FISH", "EGGS");

        assertEquals(List.of(roll, platter), ChatServiceImpl.askedForButUnsafe("i want sushi",
                List.of(roll, platter, caesar), List.of(greens)));
        assertEquals(List.of(), ChatServiceImpl.askedForButUnsafe("some greens please",
                List.of(roll, platter, caesar), List.of(greens)), "a safe dish shares the word, so no note");
        assertEquals("Sushi Roll and Sushi Platter contain fish, which is on your allergy list, so I left them out.",
                ChatServiceImpl.allergyNote(List.of(roll, platter), "fish"));
        assertEquals("Sushi Roll and Sushi Platter contain fish and shellfish, which are on your allergy list, "
                + "so I left them out.", ChatServiceImpl.allergyNote(List.of(roll, platter), "fish, shellfish"));
    }

    @Test
    void namingAnAllergenOnTheListIsExplainedToo() {
        signedInWith("BEEF");
        modelAnswers("{\"reply\": \"Sorry, there are no beef dishes on our menu.\", \"foodIds\": []}");

        final ChatResponseDto response = chatService.sendMessage(new ChatRequestDto("I want beef"));

        assertEquals("Beef is on your allergy list, so I left out Steak.", response.getAllergyNote());
        assertTrue(response.getMessage().startsWith("I couldn't find a safe alternative"), response.getMessage());
    }

    @Test
    void anAllergenAndADishItCoversGetOneSentence() {
        modelAnswers("{\"reply\": \"Try the salad.\", \"foodIds\": [1]}");

        final ChatResponseDto response = chatService
                .sendMessage(new ChatRequestDto("I'm allergic to peanuts but I really want cookies"));

        assertEquals("Peanuts are on your allergy list, so I left out Cookies.", response.getAllergyNote());
        assertEquals("Here are some safe options from the menu instead.", response.getMessage());
        assertEquals("Peanuts are on your allergy list, so I left out Cookies.", ChatServiceImpl.explainRuledOut(
                "a peanut butter sandwich", List.of(COOKIES), List.of(SALAD), "PEANUTS"));
    }

    @Test
    void anAllergenNotOnTheListIsNotExplained() {
        modelAnswers("{\"reply\": \"The steak is great.\", \"foodIds\": [4]}");

        final ChatResponseDto response = chatService.sendMessage(new ChatRequestDto("I want beef"));

        assertNull(response.getAllergyNote(), "beef is fine for a peanut allergy");
        assertEquals("The steak is great.", response.getMessage());
        assertEquals(List.of(4L), cardIds(response));
    }

    @Test
    void cardsFollowTheDishesTheReplyNames() {
        modelAnswers("{\"reply\": \"Try the tea, or the garden salad.\", \"foodIds\": [4]}");

        final ChatResponseDto response = chatService.sendMessage(new ChatRequestDto("something light"));

        assertEquals(List.of(3L, 1L), cardIds(response), "the reply named tea then salad; the id said steak");
        assertEquals("Try the tea, or the garden salad.", response.getMessage());
        assertNull(response.getAllergyNote());
    }

    @Test
    void aReplyNamingNoDishKeepsTheModelsCards() {
        modelAnswers("{\"reply\": \"Here you go.\", \"foodIds\": [4]}");

        assertEquals(List.of(4L), cardIds(chatService.sendMessage(new ChatRequestDto("dinner"))));
    }

    @Test
    void cardsAreTheModelsIdsAfterTheSafetyFilter() {
        modelAnswers("{\"reply\": \"Try these.\", \"foodIds\": [2, 999, 5, 1, 3]}");

        final ChatResponseDto response = chatService.sendMessage(new ChatRequestDto("food please"));

        assertEquals(List.of(1L, 3L), cardIds(response));
        assertEquals("Try these.", response.getMessage());
        assertEquals("I left out 1 suggestion that contains something on your allergy list. "
                + "I left out 2 suggestions that aren't available on the menu right now.", response.getNotice());
    }

    @Test
    void aCardCarriesWhatThePageNeeds() {
        modelAnswers("{\"reply\": \"Steak!\", \"foodIds\": [4]}");

        final ChatFoodDto card = chatService.sendMessage(new ChatRequestDto("dinner")).getFoods().get(0);

        assertEquals(4L, card.getId());
        assertEquals("STEAK", card.getFoodName());
        assertEquals(25, card.getPrice());
        assertEquals(List.of("MEAT", "BEEF"), card.getAllergies());
    }

    @Test
    void aReplyNamingABlockedDishIsReplaced() {
        modelAnswers("{\"reply\": \"The cookies are perfect for you!\", \"foodIds\": [2, 1]}");

        final ChatResponseDto response = chatService
                .sendMessage(new ChatRequestDto("I'm allergic to peanuts but I really want cookies"));

        assertEquals(List.of(1L), cardIds(response));
        assertFalse(response.getMessage().toLowerCase().contains("cookie"), response.getMessage());
        assertTrue(response.getNotice().contains("allergy list"));
    }

    @Test
    void aReplyNamingABlockedDishWithNothingSafeLeftSaysSo() {
        modelAnswers("{\"reply\": \"Have a cookie.\", \"foodIds\": [2]}");

        final ChatResponseDto response = chatService.sendMessage(new ChatRequestDto("cookies"));

        assertTrue(response.getFoods().isEmpty());
        assertEquals("Cookies contain peanuts, which is on your allergy list, so I left them out.",
                response.getAllergyNote());
        assertTrue(response.getMessage().startsWith("I couldn't find a safe alternative"), response.getMessage());
    }

    @Test
    void aPlainTextReplyNamingAnUnsafeDishIsReplacedToo() {
        modelAnswers("You should definitely get the cookies!");

        final ChatResponseDto response = chatService.sendMessage(new ChatRequestDto("dessert?"));

        assertTrue(response.getFoods().isEmpty());
        assertFalse(response.getMessage().toLowerCase().contains("cookie"), response.getMessage());
    }

    @Test
    void aReplyNamingADishThatIsSafeForThisCustomerIsKept() {
        signedInWith("shellfish");
        modelAnswers("{\"reply\": \"The cookies are a treat.\", \"foodIds\": [2]}");

        final ChatResponseDto response = chatService.sendMessage(new ChatRequestDto("dessert?"));

        assertEquals("The cookies are a treat.", response.getMessage());
        assertEquals(List.of(2L), cardIds(response));
    }

    @Test
    void textOutsideJsonIsShownWithoutCards() {
        modelAnswers("I think the steak would be great tonight!");

        final ChatResponseDto response = chatService.sendMessage(new ChatRequestDto("dinner?"));

        assertEquals("I think the steak would be great tonight!", response.getMessage());
        assertTrue(response.getFoods().isEmpty(), "names in free text never become cards");
    }

    @Test
    void cardsWithoutTextGetADefaultReply() {
        modelAnswers("{\"foodIds\": [1]}");

        final ChatResponseDto response = chatService.sendMessage(new ChatRequestDto("lunch"));

        assertEquals(List.of(1L), cardIds(response));
        assertFalse(response.getMessage().isBlank());
    }

    @Test
    void anEmptyAnswerGetsAFriendlyReply() {
        modelAnswers("");

        final ChatResponseDto response = chatService.sendMessage(new ChatRequestDto("lunch"));

        assertFalse(response.getMessage().isBlank());
        assertTrue(response.getFoods().isEmpty());
    }

    @Test
    void recentHistoryIsSentBetweenTheSystemMessageAndTheNewQuestion() {
        modelAnswers("{\"reply\": \"The salad is cheaper.\", \"foodIds\": [1]}");
        final ChatRequestDto request = new ChatRequestDto("anything cheaper?");
        request.setHistory(List.of(new ChatTurnDto("assistant", "Hi! I'm FoodSeer."),
                new ChatTurnDto("user", "something filling"), new ChatTurnDto("assistant", "Try the steak.")));

        chatService.sendMessage(request);

        final List<ChatTurn> conversation = sentConversation();
        assertEquals(5, conversation.size());
        assertEquals(ChatTurn.SYSTEM, conversation.get(0).role());
        assertEquals(ChatTurn.user("something filling"), conversation.get(2));
        assertEquals(ChatTurn.assistant("Try the steak."), conversation.get(3));
        assertEquals(ChatTurn.user("anything cheaper?"), conversation.get(4));
    }

    @Test
    void aCustomerWithNoRestrictionsSeesTheWholeInStockMenu() {
        signedInWith(null);
        modelAnswers("{\"reply\": \"Cookies!\", \"foodIds\": [2]}");

        final ChatResponseDto response = chatService.sendMessage(new ChatRequestDto("sweet"));

        assertEquals(List.of(2L), cardIds(response));
        assertTrue(sentConversation().get(0).content().contains("COOKIES"));
    }

    @Test
    void withoutPrefilteringTheModelSeesUnsafeDishesButTheyAreStillBlocked() {
        chatService = new ChatServiceImpl(foodRepository, userService, model, 6, false);
        modelAnswers("{\"reply\": \"Here.\", \"foodIds\": [2, 3]}");

        final ChatResponseDto response = chatService.sendMessage(new ChatRequestDto("sweet"));

        assertTrue(sentConversation().get(0).content().contains("COOKIES"));
        assertEquals(List.of(3L), cardIds(response));
    }

    @Test
    void anUnavailableModelIsNotDisguisedAsAReply() {
        when(model.complete(anyList()))
                .thenThrow(new ChatUnavailableException("The food assistant is unavailable right now."));

        // GlobalExceptionHandler turns this into 503.
        assertThrows(ChatUnavailableException.class, () -> chatService.sendMessage(new ChatRequestDto("hello")));
    }

    @Test
    void blankMessagesAreRejectedWithoutCallingTheModel() {
        for (final String blank : Arrays.asList(null, "", "   ")) {
            assertThrows(IllegalArgumentException.class, () -> chatService.sendMessage(new ChatRequestDto(blank)));
        }
        assertThrows(IllegalArgumentException.class, () -> chatService.sendMessage(null));
        verify(model, never()).complete(anyList());
    }

    @Test
    void overlongMessagesAreRejectedWithoutCallingTheModel() {
        final String tooLong = "a".repeat(ChatServiceImpl.MAX_MESSAGE_LENGTH + 1);

        assertThrows(IllegalArgumentException.class, () -> chatService.sendMessage(new ChatRequestDto(tooLong)));
        verify(model, never()).complete(anyList());
    }

    @Test
    void aMessageAtTheLimitIsAccepted() {
        modelAnswers("{\"reply\": \"ok\", \"foodIds\": []}");

        assertEquals("ok", chatService
                .sendMessage(new ChatRequestDto("a".repeat(ChatServiceImpl.MAX_MESSAGE_LENGTH))).getMessage());
    }

    @Test
    void mentionsMatchesWholeDishNamesIncludingTheSingular() {
        assertTrue(ChatServiceImpl.mentions("A cookie would be nice", "COOKIES"));
        assertTrue(ChatServiceImpl.mentions("Get the COOKIES.", "COOKIES"));
        assertTrue(ChatServiceImpl.mentions("try the ice cream!", "ICE CREAM"));
        assertFalse(ChatServiceImpl.mentions("a steak dinner", "TEA"));
        assertFalse(ChatServiceImpl.mentions("pineapple", "APPLE"));
        assertFalse(ChatServiceImpl.mentions("anything", null));
    }
}
