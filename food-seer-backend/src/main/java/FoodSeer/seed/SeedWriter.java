package FoodSeer.seed;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import FoodSeer.seed.SeedPlan.Customer;
import FoodSeer.seed.SeedPlan.Event;
import FoodSeer.seed.SeedPlan.FoodRef;
import FoodSeer.seed.SeedPlan.SeedOrder;
import FoodSeer.seed.SeedPlan.Spec;

/**
 * Writes a {@link SeedPlan} straight into MySQL with JdbcTemplate.batchUpdate.
 *
 * <p>
 * Seeds bypass the order service on purpose: going through it would reserve
 * stock, write outbox rows and push live events for thousands of orders, and
 * Hibernate can't batch inserts when ids are IDENTITY. Order ids are handed
 * out here from one past the highest order id in orders, order_events and
 * outbox_events (the last two have no foreign key, so a deleted order can
 * leave rows behind), so each order's lines and events can point at it
 * without reading generated keys back; seeding runs once at startup, before
 * anyone can place an order. With rewriteBatchedStatements=true (see
 * application.properties) each batch goes to MySQL as one multi-row INSERT.
 * </p>
 */
@Component
public class SeedWriter {

    /** Password for every seeded account. Documented in docs/command-center.md. */
    public static final String PASSWORD = "password123";

    private static final Logger LOG   = LoggerFactory.getLogger( SeedWriter.class );
    private static final int    BATCH = 1000;

    private final JdbcTemplate        jdbc;
    private final PasswordEncoder     passwordEncoder;
    private final TransactionTemplate tx;

    /**
     * @param jdbc
     *            JDBC template
     * @param passwordEncoder
     *            hashes the seeded accounts' password
     * @param transactions
     *            so a seed is all or nothing
     */
    public SeedWriter ( final JdbcTemplate jdbc, final PasswordEncoder passwordEncoder,
            final PlatformTransactionManager transactions ) {
        this.jdbc = jdbc;
        this.passwordEncoder = passwordEncoder;
        this.tx = new TransactionTemplate( transactions );
    }

    /**
     * @param username
     *            a username
     * @return true if that user exists
     */
    public boolean userExists ( final String username ) {
        final Integer n = jdbc.queryForObject( "SELECT COUNT(*) FROM users WHERE username = ?", Integer.class,
                username );
        return n != null && n > 0;
    }

    /**
     * @return the active menu, by id
     */
    public List<FoodRef> menu () {
        return jdbc.query( """
                SELECT f.id, f.food_name, f.price, f.calories, GROUP_CONCAT(a.allergies ORDER BY a.allergies) AS allergens
                FROM foods f LEFT JOIN food_allergies a ON a.food_id = f.id
                WHERE f.active = TRUE
                GROUP BY f.id, f.food_name, f.price, f.calories
                ORDER BY f.id
                """, ( rs, i ) -> new FoodRef( rs.getLong( "id" ), rs.getString( "food_name" ), rs.getInt( "price" ),
                rs.getObject( "calories", Integer.class ), rs.getString( "allergens" ) ) );
    }

    /**
     * Seeds accounts and orders under one prefix, all in one transaction.
     *
     * @param prefix
     *            e.g. "demo": accounts are demo_staff, demo_customer1.., demo_driver1..
     * @param restrictions
     *            one entry per customer: their allergy restrictions, or null
     * @param driverCount
     *            how many drivers
     * @param spec
     *            how many orders
     * @param now
     *            the current time
     * @return what was written
     */
    public Result seed ( final String prefix, final List<String> restrictions, final int driverCount,
            final Spec spec, final LocalDateTime now ) {
        final List<FoodRef> menu = menu();
        if ( menu.isEmpty() ) {
            throw new IllegalStateException( "The menu is empty, so there is nothing to order." );
        }
        return tx.execute( status -> {
            final String hash = passwordEncoder.encode( PASSWORD );
            final String staff = prefix + "_staff";

            final List<Object[]> users = new ArrayList<>();
            users.add( user( staff, "ROLE_STAFF", null, hash ) );
            for ( int i = 0; i < restrictions.size(); i++ ) {
                users.add( user( prefix + "_customer" + ( i + 1 ), "ROLE_CUSTOMER", restrictions.get( i ), hash ) );
            }
            final List<String> drivers = new ArrayList<>();
            for ( int i = 1; i <= driverCount; i++ ) {
                drivers.add( prefix + "_driver" + i );
                users.add( user( prefix + "_driver" + i, "ROLE_DRIVER", null, hash ) );
            }
            jdbc.batchUpdate( "INSERT INTO users (username, email, password, role, dietary_restrictions, active) "
                    + "VALUES (?, ?, ?, ?, ?, TRUE)", users );
            jdbc.batchUpdate( "INSERT INTO driver_stats (username, active_orders, total_deliveries, total_earnings, "
                    + "average_rating) VALUES (?, 0, 0, 0, 0)", drivers.stream().map( d -> new Object[] { d } ).toList() );

            final List<Customer> customers = jdbc.query(
                    "SELECT id, username, dietary_restrictions FROM users WHERE username LIKE ? ORDER BY id",
                    ( rs, i ) -> new Customer( rs.getLong( 1 ), rs.getString( 2 ), rs.getString( 3 ) ),
                    prefix + "\\_customer%" );

            final List<SeedOrder> orders = SeedPlan.generate( spec, SeedPlan.SEED, now, menu, customers, drivers,
                    staff );
            final int events = write( orders );
            updateDriverStats( orders );
            return new Result( orders.size(), events, customers.size(), drivers.size() );
        } );
    }

    private static Object[] user ( final String username, final String role, final String restrictions,
            final String hash ) {
        return new Object[] { username, username + "@seed.foodseer.test", hash, role, restrictions };
    }

    /** Inserts the orders and everything that hangs off them; returns the event count. */
    private int write ( final List<SeedOrder> orders ) {
        // Past every order id still in use anywhere. order_events and the outbox
        // have no foreign key to orders, so a deleted order can leave rows
        // behind; reusing its id would hand them to a seeded order.
        final Long max = jdbc.queryForObject( """
                SELECT GREATEST((SELECT COALESCE(MAX(id), 0) FROM orders),
                                (SELECT COALESCE(MAX(order_id), 0) FROM order_events),
                                (SELECT COALESCE(MAX(order_id), 0) FROM outbox_events))
                """, Long.class );
        long id = ( max == null ? 0 : max ) + 1;

        final List<Object[]> orderRows = new ArrayList<>();
        final List<Object[]> lineRows = new ArrayList<>();
        final List<Object[]> foodRows = new ArrayList<>();
        final List<Object[]> eventRows = new ArrayList<>();
        final List<Object[]> ackRows = new ArrayList<>();
        for ( final SeedOrder o : orders ) {
            final long orderId = id++;
            orderRows.add( new Object[] { orderId, o.cost(), o.deliveryCost(), "DELIVERED".equals( o.status() ),
                    ts( o.placedAt() ), o.customer().id(), o.customer().restrictions(), o.driver(), "Seeded order",
                    o.status() } );
            for ( int i = 0; i < o.lines().size(); i++ ) {
                final FoodRef f = o.lines().get( i );
                lineRows.add( new Object[] { orderId, i, f.id(), f.name(), BigDecimal.valueOf( f.price() ).setScale( 2 ),
                        f.calories(), f.allergens() } );
                foodRows.add( new Object[] { orderId, f.id() } );
            }
            for ( final Event e : o.events() ) {
                eventRows.add( new Object[] { orderId, e.type(), e.from(), e.to(), e.actor(), e.role(), ts( e.at() ) } );
                if ( "ALLERGY_ACKNOWLEDGED".equals( e.type() ) ) {
                    ackRows.add( new Object[] { orderId, e.role(), e.actor(), ts( e.at() ) } );
                }
            }
        }

        batch( "INSERT INTO orders (id, cost, delivery_cost, is_fulfilled, created_at, user_id, version, "
                + "allergy_restrictions, driver_username, name, status) VALUES (?, ?, ?, ?, ?, ?, 0, ?, ?, ?, ?)",
                orderRows );
        batch( "INSERT INTO order_lines (order_id, line_index, food_id, food_name, price, calories, allergens) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?)", lineRows );
        batch( "INSERT INTO orders_foods (order_id, foods_id) VALUES (?, ?)", foodRows );
        batch( "INSERT INTO order_events (order_id, type, from_status, to_status, actor_username, actor_role, "
                + "occurred_at) VALUES (?, ?, ?, ?, ?, ?, ?)", eventRows );
        batch( "INSERT INTO allergy_acknowledgments (order_id, actor_role, actor_username, acknowledged_at) "
                + "VALUES (?, ?, ?, ?)", ackRows );
        return eventRows.size();
    }

    /** batchUpdate in chunks, with explicit null types so MySQL never has to guess. */
    private void batch ( final String sql, final List<Object[]> rows ) {
        jdbc.batchUpdate( sql, rows, BATCH, ( ps, row ) -> {
            for ( int i = 0; i < row.length; i++ ) {
                if ( row[i] == null ) {
                    ps.setNull( i + 1, Types.NULL );
                }
                else {
                    ps.setObject( i + 1, row[i] );
                }
            }
        } );
    }

    /** Deliveries, earnings (the delivery fees, as OrderStateMachine does) and open orders per driver. */
    private void updateDriverStats ( final List<SeedOrder> orders ) {
        final Map<String, Object[]> byDriver = new LinkedHashMap<>();
        for ( final SeedOrder o : orders ) {
            if ( o.driver() == null ) {
                continue;
            }
            final Object[] s = byDriver.computeIfAbsent( o.driver(), d -> new Object[] { 0, BigDecimal.ZERO, 0 } );
            if ( "DELIVERED".equals( o.status() ) ) {
                s[0] = (int) s[0] + 1;
                s[1] = ( (BigDecimal) s[1] ).add( o.deliveryCost() );
            }
            else if ( !o.finished() ) {
                s[2] = (int) s[2] + 1;
            }
        }
        final List<Object[]> rows = new ArrayList<>();
        byDriver.forEach( ( d, s ) -> rows.add( new Object[] { s[0], s[1], s[2], d } ) );
        jdbc.batchUpdate(
                "UPDATE driver_stats SET total_deliveries = ?, total_earnings = ?, active_orders = ? WHERE username = ?",
                rows );
    }

    /**
     * Sets food amounts directly (no stock.low: nothing is reserved).
     *
     * @param amounts
     *            food id to new amount
     */
    public void setAmounts ( final Map<Long, Integer> amounts ) {
        final List<Object[]> rows = new ArrayList<>();
        amounts.forEach( ( food, amount ) -> rows.add( new Object[] { amount, food } ) );
        jdbc.batchUpdate( "UPDATE foods SET amount = ? WHERE id = ?", rows );
    }

    private static Timestamp ts ( final LocalDateTime t ) {
        return Timestamp.valueOf( t );
    }

    /**
     * Logs and returns what a seed wrote.
     *
     * @param orders
     *            orders written
     * @param events
     *            order_events written
     * @param customers
     *            customer accounts
     * @param drivers
     *            driver accounts
     */
    public record Result ( int orders, int events, int customers, int drivers ) {

        void log ( final String profile, final long millis ) {
            LOG.info( "Seeded the {} profile: {} orders, {} order events, {} customers, {} drivers in {} ms.", profile,
                    orders, events, customers, drivers, millis );
        }
    }
}
