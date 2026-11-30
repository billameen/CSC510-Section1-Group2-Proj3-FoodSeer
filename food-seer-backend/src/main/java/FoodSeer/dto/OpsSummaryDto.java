package FoodSeer.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * Everything the Command Center shows apart from the ticket board, from
 * GET /api/ops/summary. Times are in seconds. Percentages are 0–100, or null
 * when there is nothing to divide by (no delivered orders, no orders).
 *
 * @param window
 *            today, 24h or 7d
 * @param from
 *            start of the window (inclusive), server time
 * @param to
 *            end of the window (exclusive), server time
 * @param config
 *            the thresholds the page should use
 * @param totals
 *            headline numbers for the window
 * @param statusCounts
 *            orders placed in the window by their current status label
 * @param stages
 *            average and p90 time per stage, for the window
 * @param ordersPerHour
 *            orders placed in each hour of today and of yesterday
 * @param daily
 *            one entry per day for the last 7 days, oldest first, for the
 *            sparklines (always 7 days, whatever the window)
 * @param topDishes
 *            the 5 most ordered dishes in the window, cancelled orders left
 *            out
 * @param lowStock
 *            foods on the menu below the low-stock threshold, lowest first
 * @param openIncidents
 *            incidents waiting for review or for the restaurant's response
 */
public record OpsSummaryDto ( String window, LocalDateTime from, LocalDateTime to, Config config, Totals totals,
        Map<String, Long> statusCounts, List<StageStat> stages, OrdersPerHour ordersPerHour, List<DayStat> daily,
        List<DishStat> topDishes, List<LowStockItem> lowStock, List<OpenIncident> openIncidents ) {

    /** Thresholds from foodseer.ops.*. */
    public record Config ( int targetMinutes, int lowStockThreshold, int ticketAmberMinutes, int ticketRedMinutes,
            int boardColumnCap ) {
    }

    /**
     * @param orders
     *            orders placed in the window
     * @param delivered
     *            of those, delivered
     * @param cancelled
     *            of those, cancelled
     * @param open
     *            of those, still Placed, Claimed or Picked Up
     * @param onTime
     *            of the delivered ones, delivered within the target
     * @param onTimePercent
     *            onTime / delivered
     * @param cancelRate
     *            cancelled / orders, as a percentage
     * @param revenue
     *            sum of order cost (items + delivery), cancelled orders left out
     * @param avgDeliverySeconds
     *            average Placed → Delivered time
     */
    public record Totals ( long orders, long delivered, long cancelled, long open, long onTime, Double onTimePercent,
            Double cancelRate, BigDecimal revenue, Double avgDeliverySeconds ) {
    }

    /**
     * @param stage
     *            claim, pickup, delivery, or total
     * @param label
     *            e.g. "Placed → Claimed"
     * @param count
     *            orders that completed the stage
     * @param avgSeconds
     *            mean duration, or null if count is 0
     * @param p90Seconds
     *            90th percentile (nearest rank), or null if count is 0
     */
    public record StageStat ( String stage, String label, long count, Double avgSeconds, Long p90Seconds ) {
    }

    /** 24 counts each, index = hour of day. */
    public record OrdersPerHour ( long[] today, long[] yesterday ) {
    }

    /** One day of the sparklines. Same meanings as {@link Totals}. */
    public record DayStat ( LocalDate date, long orders, Double avgDeliverySeconds, Double onTimePercent,
            BigDecimal revenue, Double cancelRate ) {
    }

    /** One of the top dishes. */
    public record DishStat ( Long foodId, String name, long quantity, BigDecimal revenue ) {
    }

    /** A food below the threshold. */
    public record LowStockItem ( Long foodId, String name, int amount, int threshold ) {
    }

    /** An incident that still needs someone. */
    public record OpenIncident ( Long id, String allergen, String status, String source, LocalDateTime reportedAt,
            Integer exposedOrderCount ) {
    }
}
