package FoodSeer.dto;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * The Command Center ticket board, from GET /api/ops/board: every open order
 * (Placed, Claimed, Picked Up), oldest first. The page caps each column
 * itself, so all open tickets are returned and counted here.
 *
 * @param generatedAt
 *            server time the board was read, for working out ages
 * @param counts
 *            open orders per status label
 * @param tickets
 *            the open orders, oldest first
 */
public record OpsBoardDto ( LocalDateTime generatedAt, Map<String, Long> counts, List<Ticket> tickets ) {

    /**
     * One open order. Carries no customer details, like the live messages.
     *
     * @param id
     *            order id
     * @param status
     *            status label, e.g. "Picked Up"
     * @param placedAt
     *            when the order was placed (server time)
     * @param ageSeconds
     *            seconds since then, at generatedAt
     * @param items
     *            what was ordered, one entry per dish with its quantity
     * @param driverUsername
     *            the driver, or null while unclaimed
     * @param allergy
     *            true if the customer has allergy restrictions
     * @param allergyRestrictions
     *            the restrictions, or null
     * @param staffAcknowledged
     *            restaurant staff have acknowledged the allergy hand-off
     * @param driverAcknowledged
     *            the driver has acknowledged the allergy hand-off
     */
    public record Ticket ( Long id, String status, LocalDateTime placedAt, long ageSeconds, List<Item> items,
            String driverUsername, boolean allergy, String allergyRestrictions, boolean staffAcknowledged,
            boolean driverAcknowledged ) {
    }

    /** A dish on a ticket. */
    public record Item ( String name, int quantity ) {
    }
}
