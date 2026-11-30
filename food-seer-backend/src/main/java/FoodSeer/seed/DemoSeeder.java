package FoodSeer.seed;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import FoodSeer.ops.OpsProperties;
import FoodSeer.seed.SeedPlan.FoodRef;

/**
 * The demo seed, for showing the Command Center (SPRING_PROFILES_ACTIVE=demo).
 *
 * <ul>
 * <li>the last 7 days plus earlier today, 150–300 orders a day, with lunch and
 * dinner peaks, some late and some cancelled</li>
 * <li>8 open orders from the last half hour across the board's columns</li>
 * <li>two foods below the low-stock threshold (so the stock panel has data)
 * and three just above it (so an order or two shows stock.low live)</li>
 * <li>accounts demo_staff, demo_customer1..6 (2 and 5 have allergies) and
 * demo_driver1..4, all with password {@value SeedWriter#PASSWORD}</li>
 * </ul>
 * Runs after DataInitializer has made the menu, and does nothing if
 * demo_customer1 already exists.
 */
@Component
@Profile ( "demo" )
public class DemoSeeder {

    private static final Logger LOG = LoggerFactory.getLogger( DemoSeeder.class );

    /** Customer allergy restrictions, one per customer. */
    static final List<String> CUSTOMERS = Arrays.asList( null, "PEANUTS", null, null, "SHELLFISH,DAIRY", null );

    private final SeedWriter    writer;
    private final OpsProperties props;

    /**
     * @param writer
     *            writes the rows
     * @param props
     *            for the low-stock threshold
     */
    public DemoSeeder ( final SeedWriter writer, final OpsProperties props ) {
        this.writer = writer;
        this.props = props;
    }

    /** Seeds once the app (and its menu) is ready. */
    @EventListener ( ApplicationReadyEvent.class )
    @Order ( 10 )
    public void seed () {
        if ( writer.userExists( "demo_customer1" ) ) {
            LOG.info( "Demo seed already loaded (demo_customer1 exists) - skipping." );
            return;
        }
        final long start = System.currentTimeMillis();
        final SeedWriter.Result result = writer.seed( "demo", CUSTOMERS, 4, SeedPlan.DEMO, LocalDateTime.now() );
        writer.setAmounts( lowStock( writer.menu(), props.lowStockThreshold() ) );
        result.log( "demo", System.currentTimeMillis() - start );
    }

    /**
     * Picks five menu items from the middle of the menu (not the best
     * sellers, so they don't run out during a demo): two below the threshold
     * and three just above it.
     *
     * @param menu
     *            the menu, by id
     * @param threshold
     *            the low-stock threshold
     * @return food id to new amount
     */
    static Map<Long, Integer> lowStock ( final List<FoodRef> menu, final int threshold ) {
        final int[] amounts = { Math.max( 1, threshold - 6 ), Math.max( 1, threshold - 3 ), threshold + 1,
                threshold + 1, threshold + 2 };
        final List<FoodRef> pick = new ArrayList<>( menu.subList( Math.min( 5, menu.size() ), menu.size() ) );
        final Map<Long, Integer> out = new LinkedHashMap<>();
        for ( int i = 0; i < amounts.length && i < pick.size(); i++ ) {
            out.put( pick.get( i ).id(), amounts[i] );
        }
        return out;
    }
}
