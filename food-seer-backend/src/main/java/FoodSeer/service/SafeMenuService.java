package FoodSeer.service;

import java.util.List;
import java.util.Map;

import FoodSeer.dto.SafeMenuDto;
import FoodSeer.dto.SafetyCheckDto;
import FoodSeer.entity.User;

/**
 * Works out which dishes a customer may be shown, on the server, with the one
 * rule in {@link MenuSafety}. Pages that list food call this through
 * {@code GET /api/foods/safe} instead of filtering in the browser.
 */
public interface SafeMenuService {

    /**
     * Applies the customer's saved restrictions, budget tier and stock to the
     * active menu.
     *
     * @param user
     *            the customer
     * @return the dishes they may be shown and how many were hidden, by reason
     */
    SafeMenuDto getSafeMenuFor(User user);

    /** The most items one safety check accepts. */
    int MAX_ITEMS_PER_CHECK = 100;

    /**
     * Checks items that are not on the menu, such as the pantry pairing
     * recipes, against the customer's saved restrictions with the same rule
     * as the menu.
     *
     * @param user
     *            the customer
     * @param tagsByKey
     *            each item's allergen tags, keyed by an id the client chooses
     * @return the keys of the items that are not safe for this customer
     * @throws IllegalArgumentException
     *             if no items are sent or more than {@link #MAX_ITEMS_PER_CHECK}
     */
    SafetyCheckDto checkTags(User user, Map<String, List<String>> tagsByKey);
}
