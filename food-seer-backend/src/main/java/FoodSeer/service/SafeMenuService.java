package FoodSeer.service;

import FoodSeer.dto.SafeMenuDto;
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
}
