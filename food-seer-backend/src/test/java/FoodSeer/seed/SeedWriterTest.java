package FoodSeer.seed;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

import FoodSeer.dto.OpsBoardDto;
import FoodSeer.dto.OpsSummaryDto;
import FoodSeer.dto.OrderDto;
import FoodSeer.mapper.OrderMapper;
import FoodSeer.ops.OpsService;
import FoodSeer.ops.OpsWindow;
import FoodSeer.repositories.OrderRepository;

/**
 * Runs the seed writer's real SQL against MySQL. The seeds only run under the
 * demo and perf profiles, which no other test turns on, so without this a
 * schema change (a new NOT NULL column, a renamed table) would only show up
 * when someone starts a demo.
 *
 * <p>
 * Everything is under its own prefix and dated March 2002, so the shared test
 * database can't interfere and the summary sees only these orders.
 * </p>
 */
@SpringBootTest
class SeedWriterTest {

    private static final String        PREFIX = "seedtest";
    private static final LocalDateTime NOW    = LocalDateTime.of( 2002, 3, 15, 19, 0 );

    /** 27 finished orders over yesterday and today, plus 3 open ones; some late, some cancelled. */
    private static final SeedPlan.Spec SMALL  = new SeedPlan.Spec( 1, 0, 0, 30, 3, 0.15, 0.15 );

    @Autowired
    private SeedWriter      writer;
    @Autowired
    private JdbcTemplate    jdbc;
    @Autowired
    private OpsService      opsService;
    @Autowired
    private OrderRepository orders;
    @Autowired
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    @AfterEach
    void cleanUp () {
        final String users = "SELECT id FROM users WHERE username LIKE '" + PREFIX + "\\_%'";
        final String ours = "SELECT id FROM orders WHERE user_id IN (" + users + ")";
        for ( final String table : new String[] { "allergy_acknowledgments", "order_events", "order_lines" } ) {
            jdbc.update( "DELETE FROM " + table + " WHERE order_id IN (" + ours + ")" );
        }
        jdbc.update( "DELETE FROM orders_foods WHERE order_id IN (" + ours + ")" );
        jdbc.update( "DELETE FROM orders WHERE user_id IN (" + users + ")" );
        jdbc.update( "DELETE FROM driver_stats WHERE username LIKE '" + PREFIX + "\\_%'" );
        jdbc.update( "DELETE FROM users WHERE username LIKE '" + PREFIX + "\\_%'" );
    }

    private long count ( final String sql ) {
        return jdbc.queryForObject( sql, Long.class );
    }

    private String ourOrders () {
        return "SELECT o.id FROM orders o JOIN users u ON u.id = o.user_id WHERE u.username LIKE '" + PREFIX
                + "\\_%'";
    }

    private SeedWriter.Result seed () {
        return writer.seed( PREFIX, Arrays.asList( null, "PEANUTS", null ), 2, SMALL, NOW );
    }

    @Test
    void writesAccountsOrdersLinesAndEventsThatAgree () {
        assertFalse( writer.userExists( PREFIX + "_customer1" ) );

        final SeedWriter.Result result = seed();

        assertEquals( 30, result.orders() );
        assertEquals( 3, result.customers() );
        assertEquals( 2, result.drivers() );
        assertTrue( writer.userExists( PREFIX + "_customer1" ) );
        assertTrue( writer.userExists( PREFIX + "_staff" ) );

        // Accounts can sign in with the documented password, with the right roles.
        final String hash = jdbc.queryForObject( "SELECT password FROM users WHERE username = ?", String.class,
                PREFIX + "_driver1" );
        assertTrue( passwordEncoder.matches( SeedWriter.PASSWORD, hash ) );
        assertEquals( "ROLE_STAFF", jdbc.queryForObject( "SELECT role FROM users WHERE username = ?", String.class,
                PREFIX + "_staff" ) );
        assertEquals( "PEANUTS", jdbc.queryForObject( "SELECT dietary_restrictions FROM users WHERE username = ?",
                String.class, PREFIX + "_customer2" ) );

        // Every row it reported is there, and the tables agree with each other.
        final String ours = ourOrders();
        assertEquals( 30, count( "SELECT COUNT(*) FROM (" + ours + ") x" ) );
        assertEquals( result.events(), count( "SELECT COUNT(*) FROM order_events WHERE order_id IN (" + ours + ")" ) );
        assertEquals( 30, count( "SELECT COUNT(*) FROM order_events WHERE type = 'PLACED' AND order_id IN (" + ours
                + ")" ), "one PLACED event per order" );
        assertEquals( count( "SELECT COUNT(*) FROM order_lines WHERE order_id IN (" + ours + ")" ),
                count( "SELECT COUNT(*) FROM orders_foods WHERE order_id IN (" + ours + ")" ),
                "a line and a food link per unit" );
        assertEquals(
                count( "SELECT COUNT(*) FROM order_events WHERE type = 'ALLERGY_ACKNOWLEDGED' AND order_id IN (" + ours
                        + ")" ),
                count( "SELECT COUNT(*) FROM allergy_acknowledgments WHERE order_id IN (" + ours + ")" ),
                "an acknowledgment row for each acknowledgment event" );
        assertEquals( 0, count( "SELECT COUNT(*) FROM orders WHERE status = 'DELIVERED' AND is_fulfilled = 0 AND id IN ("
                + ours + ")" ) );

        // Driver totals match the delivered orders.
        assertEquals( count( "SELECT COUNT(*) FROM orders WHERE status = 'DELIVERED' AND id IN (" + ours + ")" ),
                count( "SELECT COALESCE(SUM(total_deliveries), 0) FROM driver_stats WHERE username LIKE '" + PREFIX
                        + "\\_%'" ) );
    }

    /**
     * Regression: ids used to start at MAX(orders.id) + 1. order_events has no
     * foreign key, so a deleted order's events stayed behind and the first
     * seeded order inherited them.
     */
    @Test
    void doesNotReuseTheIdOfADeletedOrderWithEventsLeft () {
        final long stray = jdbc.queryForObject( "SELECT COALESCE(MAX(id), 0) FROM orders", Long.class ) + 1;
        jdbc.update( "INSERT INTO order_events (order_id, type, to_status, occurred_at) VALUES (?, 'PLACED', 'PLACED', ?)",
                stray, java.sql.Timestamp.valueOf( NOW.minusHours( 3 ) ) );
        try {
            final SeedWriter.Result result = seed();
            final List<Long> ids = jdbc.queryForList( ourOrders(), Long.class );
            assertFalse( ids.contains( stray ), "a seeded order took the stray events' id" );
            assertEquals( result.events(),
                    count( "SELECT COUNT(*) FROM order_events WHERE order_id IN (" + ourOrders() + ")" ) );
        }
        finally {
            jdbc.update( "DELETE FROM order_events WHERE order_id = ?", stray );
        }
    }

    @Test
    @Transactional
    void hibernateReadsTheSeededOrders () {
        seed();
        final List<Long> ids = jdbc.queryForList( ourOrders(), Long.class );
        for ( final Long id : ids ) {
            final OrderDto dto = OrderMapper.mapToOrderDto( orders.findById( id ).orElseThrow() );
            assertNotNull( dto.getStatus() );
            assertFalse( dto.getFoods().isEmpty(), "order " + id + " has its foods" );
            assertTrue( dto.getCost().signum() > 0 );
        }
    }

    @Test
    void theCommandCenterSeesTheSeed () {
        seed();
        final OpsSummaryDto summary = opsService.summary( OpsWindow.D7, NOW );
        final OpsSummaryDto.Totals t = summary.totals();
        assertEquals( 30, t.orders() );
        assertEquals( 30, t.delivered() + t.cancelled() + t.open() );
        assertEquals( 3, t.open() );
        assertTrue( t.delivered() > 0 && t.revenue().signum() > 0 );
        assertNotNull( t.avgDeliverySeconds() );
        assertTrue( summary.stages().stream().allMatch( s -> s.count() > 0 ), "every stage has data" );
        assertFalse( summary.topDishes().isEmpty() );

        final List<Long> ids = jdbc.queryForList( ourOrders(), Long.class );
        final List<OpsBoardDto.Ticket> tickets = opsService.board( NOW ).tickets().stream()
                .filter( ticket -> ids.contains( ticket.id() ) ).toList();
        assertEquals( 3, tickets.size(), "the open orders are on the board" );
        assertTrue( tickets.stream().allMatch( ticket -> !ticket.items().isEmpty() ) );
    }

    @Test
    void setAmountsChangesOnlyTheGivenFoods () {
        final SeedPlan.FoodRef first = writer.menu().get( 0 );
        final Integer before = jdbc.queryForObject( "SELECT amount FROM foods WHERE id = ?", Integer.class,
                first.id() );
        try {
            writer.setAmounts( Map.of( first.id(), 3 ) );
            assertEquals( 3, jdbc.queryForObject( "SELECT amount FROM foods WHERE id = ?", Integer.class, first.id() ) );
        }
        finally {
            writer.setAmounts( Map.of( first.id(), before ) );
        }
    }
}
