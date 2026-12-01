package FoodSeer.dto;

import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * The assistant's answer.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ChatResponseDto {
    /** The assistant's reply text; always present */
    private String message;

    /**
     * Dishes to show as cards, already checked against the menu, stock and
     * the customer's allergies; empty when the assistant is not recommending
     * food
     */
    private List<ChatFoodDto> foods = List.of();

    /**
     * Set when suggestions were left out because they were unsafe or
     * unavailable, so the page can say so; null otherwise
     */
    private String notice;

    /**
     * Names of the menu dishes the model was not shown because they contain
     * something on the customer's allergy list, so the page can say what was
     * hidden; empty when nothing was
     */
    private List<String> hiddenForAllergies = List.of();

    /**
     * Set when the customer asked for a dish their allergies rule out, in the
     * server's own words ("Salmon contains fish, which is on your allergy
     * list, so I left it out."); null otherwise
     */
    private String allergyNote;

    /**
     * Creates an answer with cards and a notice, hiding nothing.
     *
     * @param message
     *            the reply text
     * @param foods
     *            the checked dishes to show as cards
     * @param notice
     *            what was left out, or null
     */
    public ChatResponseDto(final String message, final List<ChatFoodDto> foods, final String notice) {
        this(message, foods, notice, List.of(), null);
    }

    /**
     * Creates a text-only answer.
     *
     * @param message
     *            the reply text
     */
    public ChatResponseDto(final String message) {
        this.message = message;
    }
}
