package FoodSeer.ops;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import FoodSeer.dto.OpsSummaryDto.DayStat;
import FoodSeer.dto.OpsSummaryDto.DishStat;
import FoodSeer.dto.OpsSummaryDto.LowStockItem;
import FoodSeer.dto.OpsSummaryDto.OpenIncident;
import FoodSeer.dto.OpsSummaryDto.StageStat;

/**
 * The Command Center's numbers, computed in MySQL from order_events rather
 * than by loading orders into Java.
 *
 * <p>
 * Every query starts from the same two CTEs ({@link #STAGES}):
 * <ol>
 * <li><b>placed</b>: the orders with a PLACED event in [from, to). This is
 * the only part that filters order_events by time, and it is what
 * idx_order_events_type_time (V3) serves. Orders from before Milestone 6 only
 * have an IMPORTED event, with no real stage times, so they never get in.</li>
 * <li><b>stages</b>: one row per such order with the time of each stage, from
 * MIN(CASE WHEN type = ... THEN occurred_at END) ... GROUP BY order_id. It
 * keys on the event type, not to_status, because an ALLERGY_ACKNOWLEDGED
 * event repeats the order's current status.</li>
 * </ol>
 * MySQL has no PERCENTILE_CONT, so p90 is the nearest-rank percentile: sort
 * the durations with ROW_NUMBER() and take the row at CEIL(0.9 * n).
 * </p>
 */
@Repository
public class OpsStatsRepository {

    /** The shared CTEs. Parameters: :from, :to. */
    static final String STAGES = """
            WITH placed AS (
                SELECT order_id, MIN(occurred_at) AS placed_at
                FROM order_events
                WHERE type = 'PLACED' AND occurred_at >= :from AND occurred_at < :to
                GROUP BY order_id
            ),
            stages AS (
                SELECT p.order_id, p.placed_at,
                       MIN(CASE WHEN e.type = 'CLAIMED'   THEN e.occurred_at END) AS claimed_at,
                       MIN(CASE WHEN e.type = 'PICKED_UP' THEN e.occurred_at END) AS picked_up_at,
                       MIN(CASE WHEN e.type = 'DELIVERED' THEN e.occurred_at END) AS delivered_at,
                       MIN(CASE WHEN e.type = 'CANCELLED' THEN e.occurred_at END) AS cancelled_at
                FROM placed p
                JOIN order_events e ON e.order_id = p.order_id
                GROUP BY p.order_id, p.placed_at
            )
            """;

    /** Average and p90 per stage. Stage codes are short so UNION typing can't truncate them. */
    static final String STAGE_STATS = STAGES + """
            , durations AS (
                SELECT 'claim' AS stage, TIMESTAMPDIFF(SECOND, placed_at, claimed_at) AS d
                  FROM stages WHERE claimed_at IS NOT NULL
                UNION ALL
                SELECT 'pickup', TIMESTAMPDIFF(SECOND, claimed_at, picked_up_at)
                  FROM stages WHERE claimed_at IS NOT NULL AND picked_up_at IS NOT NULL
                UNION ALL
                SELECT 'delivery', TIMESTAMPDIFF(SECOND, picked_up_at, delivered_at)
                  FROM stages WHERE picked_up_at IS NOT NULL AND delivered_at IS NOT NULL
                UNION ALL
                SELECT 'total', TIMESTAMPDIFF(SECOND, placed_at, delivered_at)
                  FROM stages WHERE delivered_at IS NOT NULL
            ),
            ranked AS (
                SELECT stage, d,
                       ROW_NUMBER() OVER (PARTITION BY stage ORDER BY d) AS rn,
                       COUNT(*)     OVER (PARTITION BY stage)            AS n
                FROM durations
            )
            SELECT stage, COUNT(*) AS n, AVG(d) AS avg_s,
                   MAX(CASE WHEN rn = CEIL(0.9 * n) THEN d END) AS p90_s
            FROM ranked
            GROUP BY stage
            """;

    /** Headline counts. Extra parameter: :targetSeconds. */
    static final String TOTALS = STAGES + """
            SELECT COUNT(*) AS orders,
                   COALESCE(SUM(s.delivered_at IS NOT NULL), 0) AS delivered,
                   COALESCE(SUM(s.cancelled_at IS NOT NULL), 0) AS cancelled,
                   COALESCE(SUM(s.delivered_at IS NOT NULL
                                AND TIMESTAMPDIFF(SECOND, s.placed_at, s.delivered_at) <= :targetSeconds), 0) AS on_time,
                   COALESCE(SUM(s.delivered_at IS NULL AND s.cancelled_at IS NULL AND s.claimed_at IS NULL), 0) AS open_placed,
                   COALESCE(SUM(s.delivered_at IS NULL AND s.cancelled_at IS NULL AND s.claimed_at IS NOT NULL
                                AND s.picked_up_at IS NULL), 0) AS open_claimed,
                   COALESCE(SUM(s.delivered_at IS NULL AND s.cancelled_at IS NULL AND s.picked_up_at IS NOT NULL), 0) AS open_picked_up,
                   COALESCE(SUM(CASE WHEN s.cancelled_at IS NULL THEN o.cost END), 0) AS revenue
            FROM stages s
            LEFT JOIN orders o ON o.id = s.order_id
            """;

    /** One row per day. Extra parameter: :targetSeconds. */
    static final String DAILY = STAGES + """
            SELECT DATE(s.placed_at) AS day,
                   COUNT(*) AS orders,
                   COALESCE(SUM(s.delivered_at IS NOT NULL), 0) AS delivered,
                   COALESCE(SUM(s.cancelled_at IS NOT NULL), 0) AS cancelled,
                   COALESCE(SUM(s.delivered_at IS NOT NULL
                                AND TIMESTAMPDIFF(SECOND, s.placed_at, s.delivered_at) <= :targetSeconds), 0) AS on_time,
                   AVG(CASE WHEN s.delivered_at IS NOT NULL
                            THEN TIMESTAMPDIFF(SECOND, s.placed_at, s.delivered_at) END) AS avg_delivery_s,
                   COALESCE(SUM(CASE WHEN s.cancelled_at IS NULL THEN o.cost END), 0) AS revenue
            FROM stages s
            LEFT JOIN orders o ON o.id = s.order_id
            GROUP BY DATE(s.placed_at)
            ORDER BY day
            """;

    /** Orders placed per (day, hour). Only needs the placed CTE. */
    static final String HOURLY = """
            WITH placed AS (
                SELECT order_id, MIN(occurred_at) AS placed_at
                FROM order_events
                WHERE type = 'PLACED' AND occurred_at >= :from AND occurred_at < :to
                GROUP BY order_id
            )
            SELECT DATE(placed_at) AS day, HOUR(placed_at) AS hour, COUNT(*) AS orders
            FROM placed
            GROUP BY DATE(placed_at), HOUR(placed_at)
            """;

    /** The five most ordered dishes; order_lines has one row per unit. */
    static final String TOP_DISHES = STAGES + """
            SELECT l.food_id, l.food_name, COUNT(*) AS qty, COALESCE(SUM(l.price), 0) AS revenue
            FROM stages s
            JOIN order_lines l ON l.order_id = s.order_id
            WHERE s.cancelled_at IS NULL
            GROUP BY l.food_id, l.food_name
            ORDER BY qty DESC, l.food_name
            LIMIT 5
            """;

    static final String LOW_STOCK = """
            SELECT id, food_name, amount FROM foods
            WHERE active = TRUE AND amount < :threshold
            ORDER BY amount, food_name
            """;

    /** Waiting for staff review, or confirmed but not yet acknowledged by the restaurant. */
    static final String OPEN_INCIDENTS = """
            SELECT id, allergen, COALESCE(status, 'ACTIVE') AS status, report_source, reported_at, exposed_order_count
            FROM incidents
            WHERE status = 'PENDING_REVIEW'
               OR ((status IS NULL OR status = 'ACTIVE') AND restaurant_acknowledged_at IS NULL)
            ORDER BY reported_at DESC
            LIMIT 20
            """;

    private static final Map<String, String> STAGE_LABELS = new LinkedHashMap<>();
    static {
        STAGE_LABELS.put( "claim", "Placed → Claimed" );
        STAGE_LABELS.put( "pickup", "Claimed → Picked Up" );
        STAGE_LABELS.put( "delivery", "Picked Up → Delivered" );
        STAGE_LABELS.put( "total", "Placed → Delivered" );
    }

    private final NamedParameterJdbcTemplate jdbc;

    /**
     * @param jdbc
     *            Spring's named-parameter JDBC template
     */
    public OpsStatsRepository ( final NamedParameterJdbcTemplate jdbc ) {
        this.jdbc = jdbc;
    }

    private static MapSqlParameterSource range ( final LocalDateTime from, final LocalDateTime to ) {
        return new MapSqlParameterSource().addValue( "from", from ).addValue( "to", to );
    }

    /**
     * Raw counts for orders placed in [from, to).
     *
     * @param from
     *            inclusive
     * @param to
     *            exclusive
     * @param targetSeconds
     *            on-time limit, Placed → Delivered
     * @return the counts
     */
    public Counts totals ( final LocalDateTime from, final LocalDateTime to, final long targetSeconds ) {
        return jdbc.queryForObject( TOTALS, range( from, to ).addValue( "targetSeconds", targetSeconds ),
                ( rs, i ) -> new Counts( rs.getLong( "orders" ), rs.getLong( "delivered" ), rs.getLong( "cancelled" ),
                        rs.getLong( "on_time" ), rs.getLong( "open_placed" ), rs.getLong( "open_claimed" ),
                        rs.getLong( "open_picked_up" ), money( rs, "revenue" ) ) );
    }

    /**
     * @param from
     *            inclusive
     * @param to
     *            exclusive
     * @return the four stages in order (claim, pickup, delivery, total), with
     *         null times for a stage no order completed
     */
    public List<StageStat> stageStats ( final LocalDateTime from, final LocalDateTime to ) {
        final Map<String, StageStat> found = new LinkedHashMap<>();
        jdbc.query( STAGE_STATS, range( from, to ), rs -> {
            final String stage = rs.getString( "stage" );
            found.put( stage, new StageStat( stage, STAGE_LABELS.get( stage ), rs.getLong( "n" ),
                    rs.getDouble( "avg_s" ), rs.getLong( "p90_s" ) ) );
        } );
        final List<StageStat> stats = new ArrayList<>();
        STAGE_LABELS.forEach( ( stage, label ) -> stats
                .add( found.getOrDefault( stage, new StageStat( stage, label, 0, null, null ) ) ) );
        return stats;
    }

    /**
     * @param from
     *            inclusive
     * @param to
     *            exclusive
     * @param targetSeconds
     *            on-time limit
     * @return one entry per day that had orders, oldest first
     */
    public List<DayRow> daily ( final LocalDateTime from, final LocalDateTime to, final long targetSeconds ) {
        return jdbc.query( DAILY, range( from, to ).addValue( "targetSeconds", targetSeconds ),
                ( rs, i ) -> new DayRow( rs.getObject( "day", LocalDate.class ), rs.getLong( "orders" ),
                        rs.getLong( "delivered" ), rs.getLong( "cancelled" ), rs.getLong( "on_time" ),
                        nullableDouble( rs, "avg_delivery_s" ), money( rs, "revenue" ) ) );
    }

    /**
     * @param from
     *            inclusive
     * @param to
     *            exclusive
     * @return orders placed per day and hour of day (0–23)
     */
    public Map<LocalDate, long[]> ordersPerHour ( final LocalDateTime from, final LocalDateTime to ) {
        final Map<LocalDate, long[]> byDay = new LinkedHashMap<>();
        jdbc.query( HOURLY, range( from, to ), rs -> {
            byDay.computeIfAbsent( rs.getObject( "day", LocalDate.class ), d -> new long[24] )[rs
                    .getInt( "hour" )] = rs.getLong( "orders" );
        } );
        return byDay;
    }

    /**
     * @param from
     *            inclusive
     * @param to
     *            exclusive
     * @return up to five dishes, most ordered first
     */
    public List<DishStat> topDishes ( final LocalDateTime from, final LocalDateTime to ) {
        return jdbc.query( TOP_DISHES, range( from, to ), ( rs, i ) -> new DishStat(
                rs.getObject( "food_id", Long.class ), rs.getString( "food_name" ), rs.getLong( "qty" ),
                money( rs, "revenue" ) ) );
    }

    /**
     * @param threshold
     *            low-stock threshold
     * @return active foods below it, lowest first
     */
    public List<LowStockItem> lowStock ( final int threshold ) {
        return jdbc.query( LOW_STOCK, new MapSqlParameterSource( "threshold", threshold ), ( rs, i ) -> new LowStockItem(
                rs.getLong( "id" ), rs.getString( "food_name" ), rs.getInt( "amount" ), threshold ) );
    }

    /**
     * @return up to 20 open incidents, newest first
     */
    public List<OpenIncident> openIncidents () {
        return jdbc.query( OPEN_INCIDENTS, new MapSqlParameterSource(), ( rs, i ) -> new OpenIncident(
                rs.getLong( "id" ), rs.getString( "allergen" ), rs.getString( "status" ),
                rs.getString( "report_source" ), rs.getObject( "reported_at", LocalDateTime.class ),
                rs.getObject( "exposed_order_count", Integer.class ) ) );
    }

    private static BigDecimal money ( final ResultSet rs, final String column ) throws SQLException {
        final BigDecimal value = rs.getBigDecimal( column );
        return value == null ? BigDecimal.ZERO.setScale( 2 ) : value.setScale( 2, RoundingMode.HALF_UP );
    }

    private static Double nullableDouble ( final ResultSet rs, final String column ) throws SQLException {
        final double value = rs.getDouble( column );
        return rs.wasNull() ? null : value;
    }

    /**
     * Raw counts for a window.
     *
     * @param orders
     *            orders placed
     * @param delivered
     *            delivered
     * @param cancelled
     *            cancelled
     * @param onTime
     *            delivered within the target
     * @param openPlaced
     *            still Placed
     * @param openClaimed
     *            still Claimed
     * @param openPickedUp
     *            still Picked Up
     * @param revenue
     *            cost of the orders that weren't cancelled
     */
    public record Counts ( long orders, long delivered, long cancelled, long onTime, long openPlaced,
            long openClaimed, long openPickedUp, BigDecimal revenue ) {
    }

    /**
     * One day of raw counts.
     *
     * @param day
     *            the day
     * @param orders
     *            orders placed
     * @param delivered
     *            delivered
     * @param cancelled
     *            cancelled
     * @param onTime
     *            delivered within the target
     * @param avgDeliverySeconds
     *            mean Placed → Delivered, or null
     * @param revenue
     *            cost of the orders that weren't cancelled
     */
    public record DayRow ( LocalDate day, long orders, long delivered, long cancelled, long onTime,
            Double avgDeliverySeconds, BigDecimal revenue ) {

        /** @return as a sparkline point */
        public DayStat toStat () {
            return new DayStat( day, orders, avgDeliverySeconds, OpsMath.percent( onTime, delivered ), revenue,
                    OpsMath.percent( cancelled, orders ) );
        }
    }
}
