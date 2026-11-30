package FoodSeer.ops;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;

import FoodSeer.dto.OpsSummaryDto;
import FoodSeer.dto.OpsSummaryDto.DishStat;
import FoodSeer.dto.OpsSummaryDto.StageStat;
import FoodSeer.entity.User;
import FoodSeer.repositories.UserRepository;

/**
 * Checks the Command Center SQL against values worked out by hand.
 *
 * <p>
 * The test database is shared by the whole suite, so every row here is dated
 * June 2001, and every query is asked about June 2001 only. Nothing else in
 * the database can fall in that range.
 * </p>
 *
 * <p>
 * The fixed set (target 45 min, "now" = 2001-06-15 20:00):
 * </p>
 * <ul>
 * <li>Ten delivered orders, i = 1..10, placed at 12:0i. Claimed i minutes
 * later, picked up 5 minutes after that, delivered 5·i minutes after that.
 * Each costs 10.00 and has a Burger; orders 1–3 also have Fries.
 * <ul>
 * <li>claim: 60·i s, so avg 330 s, p90 = 9th of 10 = 540 s</li>
 * <li>pickup: 300 s each, so avg 300, p90 300</li>
 * <li>delivery: 300·i s, so avg 1650, p90 2700</li>
 * <li>total: 300 + 360·i s = 11, 17, 23, 29, 35, 41, 47, 53, 59, 65 min, so
 * avg 2280 s, p90 3540 s, and 6 of 10 within 45 min = 60.0 % on time</li>
 * </ul>
 * </li>
 * <li>One order placed 13:00 and cancelled at once (cost 99.00, a Lobster):
 * counted in orders and cancel rate, not in revenue, dishes or times.</li>
 * <li>One order placed 19:30 and still open (cost 5.00, a Salad).</li>
 * <li>One order from yesterday, 18:00, delivered: outside "today".</li>
 * </ul>
 * <p>
 * So today: 12 orders, cancel rate 1/12 = 8.3 %, revenue 105.00.
 * </p>
 */
@SpringBootTest
class OpsStatsTest {

    private static final LocalDateTime NOW = LocalDateTime.of( 2001, 6, 15, 20, 0 );
    private static final LocalDate     TODAY = NOW.toLocalDate();
    private static final List<String>  DISHES = List.of( "Burger", "Fries", "Lobster", "Salad", "Soup" );

    @Autowired
    private OpsService     opsService;
    @Autowired
    private OpsStatsRepository stats;
    @Autowired
    private JdbcTemplate   jdbc;
    @Autowired
    private UserRepository users;

    private final List<Long> orderIds = new ArrayList<>();
    private Long             userId;

    @BeforeEach
    void setUp () {
        cleanUp();
        userId = users.save( User.builder().username( "ops_stats_customer" ).email( "ops_stats@example.test" )
                .password( "x" ).role( "ROLE_CUSTOMER" ).build() ).getId();
    }

    @AfterEach
    void cleanUp () {
        for ( final Long id : orderIds ) {
            jdbc.update( "DELETE FROM order_events WHERE order_id = ?", id );
            jdbc.update( "DELETE FROM order_lines WHERE order_id = ?", id );
            jdbc.update( "DELETE FROM orders WHERE id = ?", id );
        }
        orderIds.clear();
        users.findByUsername( "ops_stats_customer" ).ifPresent( users::delete );
    }

    // ---- helpers ------------------------------------------------------------

    private long order ( final String cost, final String... dishes ) {
        final GeneratedKeyHolder key = new GeneratedKeyHolder();
        jdbc.update( con -> {
            final PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO orders (cost, delivery_cost, is_fulfilled, created_at, user_id, version, name, status) "
                            + "VALUES (?, 0, 0, ?, ?, 0, 'ops test', 'PLACED')",
                    Statement.RETURN_GENERATED_KEYS );
            ps.setBigDecimal( 1, new BigDecimal( cost ) );
            ps.setTimestamp( 2, Timestamp.valueOf( NOW ) );
            ps.setLong( 3, userId );
            return ps;
        }, key );
        final long id = key.getKey().longValue();
        orderIds.add( id );
        for ( int i = 0; i < dishes.length; i++ ) {
            jdbc.update( "INSERT INTO order_lines (order_id, line_index, food_id, food_name, price) VALUES (?, ?, ?, ?, ?)",
                    id, i, 900_000L + DISHES.indexOf( dishes[i] ), dishes[i], new BigDecimal( "4.00" ) );
        }
        return id;
    }

    private void event ( final long orderId, final String type, final String to, final LocalDateTime at ) {
        jdbc.update( "INSERT INTO order_events (order_id, type, to_status, occurred_at) VALUES (?, ?, ?, ?)", orderId,
                type, to, Timestamp.valueOf( at ) );
    }

    /** The fixed set described in the class comment. */
    private void loadFixedSet () {
        for ( int i = 1; i <= 10; i++ ) {
            final long id = i <= 3 ? order( "10.00", "Burger", "Fries" ) : order( "10.00", "Burger" );
            final LocalDateTime placed = TODAY.atTime( 12, i );
            final LocalDateTime claimed = placed.plusMinutes( i );
            final LocalDateTime pickedUp = claimed.plusMinutes( 5 );
            event( id, "PLACED", "PLACED", placed );
            event( id, "CLAIMED", "CLAIMED", claimed );
            // An acknowledgment repeats the current status; it must not count as a stage.
            event( id, "ALLERGY_ACKNOWLEDGED", "CLAIMED", claimed.plusMinutes( 1 ) );
            event( id, "PICKED_UP", "PICKED_UP", pickedUp );
            event( id, "DELIVERED", "DELIVERED", pickedUp.plusMinutes( 5L * i ) );
        }
        final long cancelled = order( "99.00", "Lobster" );
        event( cancelled, "PLACED", "PLACED", TODAY.atTime( 13, 0 ) );
        event( cancelled, "CANCELLED", "CANCELLED", TODAY.atTime( 13, 2 ) );

        final long open = order( "5.00", "Salad" );
        event( open, "PLACED", "PLACED", TODAY.atTime( 19, 30 ) );

        final long yesterday = order( "7.00", "Soup" );
        final LocalDateTime y = TODAY.minusDays( 1 ).atTime( 18, 0 );
        event( yesterday, "PLACED", "PLACED", y );
        event( yesterday, "CLAIMED", "CLAIMED", y.plusMinutes( 2 ) );
        event( yesterday, "PICKED_UP", "PICKED_UP", y.plusMinutes( 10 ) );
        event( yesterday, "DELIVERED", "DELIVERED", y.plusMinutes( 30 ) );
    }

    private static StageStat stage ( final List<StageStat> stages, final String code ) {
        return stages.stream().filter( s -> s.stage().equals( code ) ).findFirst().orElseThrow();
    }

    // ---- tests ----------------------------------------------------------------

    @Test
    void stageTimesAndP90MatchHandComputedValues () {
        loadFixedSet();
        final List<StageStat> stages = stats.stageStats( TODAY.atStartOfDay(), NOW );

        assertEquals( 10, stage( stages, "claim" ).count() );
        assertEquals( 330.0, stage( stages, "claim" ).avgSeconds(), 0.001 );
        assertEquals( 540L, stage( stages, "claim" ).p90Seconds() );

        assertEquals( 300.0, stage( stages, "pickup" ).avgSeconds(), 0.001 );
        assertEquals( 300L, stage( stages, "pickup" ).p90Seconds() );

        assertEquals( 1650.0, stage( stages, "delivery" ).avgSeconds(), 0.001 );
        assertEquals( 2700L, stage( stages, "delivery" ).p90Seconds() );

        assertEquals( 2280.0, stage( stages, "total" ).avgSeconds(), 0.001 );
        assertEquals( 3540L, stage( stages, "total" ).p90Seconds() );
        assertEquals( "Placed → Claimed", stage( stages, "claim" ).label() );
    }

    @Test
    void summaryTotalsOnTimeCancelRateRevenueAndDishes () {
        loadFixedSet();
        final OpsSummaryDto s = opsService.summary( OpsWindow.TODAY, NOW );

        assertEquals( 12, s.totals().orders() );
        assertEquals( 10, s.totals().delivered() );
        assertEquals( 1, s.totals().cancelled() );
        assertEquals( 1, s.totals().open() );
        assertEquals( 6, s.totals().onTime() );
        assertEquals( 60.0, s.totals().onTimePercent() );
        assertEquals( 8.3, s.totals().cancelRate() );
        assertEquals( new BigDecimal( "105.00" ), s.totals().revenue() );
        assertEquals( 2280.0, s.totals().avgDeliverySeconds(), 0.001 );

        assertEquals( Map.of( "Placed", 1L, "Claimed", 0L, "Picked Up", 0L, "Delivered", 10L, "Cancelled", 1L ),
                s.statusCounts() );

        final Map<String, Long> dishes = s.topDishes().stream()
                .collect( Collectors.toMap( DishStat::name, DishStat::quantity ) );
        assertEquals( Map.of( "Burger", 10L, "Fries", 3L, "Salad", 1L ), dishes );
        assertEquals( "Burger", s.topDishes().get( 0 ).name() );
    }

    @Test
    void ordersPerHourAndDailySparklines () {
        loadFixedSet();
        final OpsSummaryDto s = opsService.summary( OpsWindow.TODAY, NOW );

        final long[] today = new long[24];
        today[12] = 10;
        today[13] = 1;
        today[19] = 1;
        assertArrayEquals( today, s.ordersPerHour().today() );
        final long[] yesterday = new long[24];
        yesterday[18] = 1;
        assertArrayEquals( yesterday, s.ordersPerHour().yesterday() );

        assertEquals( 7, s.daily().size() );
        assertEquals( TODAY.minusDays( 6 ), s.daily().get( 0 ).date() );
        assertEquals( 0, s.daily().get( 0 ).orders() );
        assertNull( s.daily().get( 0 ).onTimePercent() );
        assertEquals( 1, s.daily().get( 5 ).orders() );
        assertEquals( 100.0, s.daily().get( 5 ).onTimePercent() );
        assertEquals( 12, s.daily().get( 6 ).orders() );
        assertEquals( 60.0, s.daily().get( 6 ).onTimePercent() );
    }

    @Test
    void windowsCoverTheRightDays () {
        loadFixedSet();
        assertEquals( 12, opsService.summary( OpsWindow.TODAY, NOW ).totals().orders() );
        // 24h from 2001-06-14 20:00 misses yesterday's 18:00 order.
        assertEquals( 12, opsService.summary( OpsWindow.H24, NOW ).totals().orders() );
        assertEquals( 13, opsService.summary( OpsWindow.D7, NOW ).totals().orders() );
        // At 17:00, 24h reaches back to 2001-06-14 17:00: yesterday's order is in,
        // today's 19:30 order hasn't happened yet.
        assertEquals( 12, opsService.summary( OpsWindow.H24, NOW.minusHours( 3 ) ).totals().orders() );
    }

    @Test
    void importedOrdersAreLeftOutOfTimeAverages () {
        // A pre-M6 order: one IMPORTED event, dated when the backfill ran.
        final long importedOnly = order( "10.00", "Burger" );
        event( importedOnly, "IMPORTED", "DELIVERED", TODAY.atTime( 12, 0 ) );
        // A pre-M6 order that was still open at backfill, then delivered after M6:
        // it has a real DELIVERED event but no PLACED one, so no real stage times.
        final long importedThenDelivered = order( "10.00", "Burger" );
        event( importedThenDelivered, "IMPORTED", "PICKED_UP", TODAY.atTime( 12, 0 ) );
        event( importedThenDelivered, "DELIVERED", "DELIVERED", TODAY.atTime( 12, 1 ) );
        // One real order, so there is something to average: 20 minutes in total.
        final long real = order( "10.00", "Burger" );
        event( real, "PLACED", "PLACED", TODAY.atTime( 12, 0 ) );
        event( real, "CLAIMED", "CLAIMED", TODAY.atTime( 12, 5 ) );
        event( real, "PICKED_UP", "PICKED_UP", TODAY.atTime( 12, 10 ) );
        event( real, "DELIVERED", "DELIVERED", TODAY.atTime( 12, 20 ) );

        final OpsSummaryDto s = opsService.summary( OpsWindow.TODAY, NOW );
        assertEquals( 1, s.totals().orders() );
        assertEquals( 1, s.totals().delivered() );
        assertEquals( 1200.0, s.totals().avgDeliverySeconds(), 0.001 );
        for ( final StageStat st : s.stages() ) {
            assertEquals( 1, st.count(), st.stage() );
        }
        assertEquals( 300.0, stage( s.stages(), "claim" ).avgSeconds(), 0.001 );
        assertEquals( 600.0, stage( s.stages(), "delivery" ).avgSeconds(), 0.001 );
    }

    @Test
    void emptyWindowHasNullTimesAndPercentages () {
        final OpsSummaryDto s = opsService.summary( OpsWindow.TODAY, NOW );
        assertEquals( 0, s.totals().orders() );
        assertNull( s.totals().onTimePercent() );
        assertNull( s.totals().cancelRate() );
        assertNull( s.totals().avgDeliverySeconds() );
        assertEquals( 4, s.stages().size() );
        assertNull( stage( s.stages(), "claim" ).p90Seconds() );
        assertEquals( BigDecimal.ZERO.setScale( 2 ), s.totals().revenue() );
    }
}
