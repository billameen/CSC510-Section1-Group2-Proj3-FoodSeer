package FoodSeer.seed;

import java.time.LocalDateTime;
import java.util.Collections;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * The perf seed, for the /api/ops/summary timing check only
 * (SPRING_PROFILES_ACTIVE=perf). Never use it for a demo: 10,000 orders in a
 * week makes every number look fake. Load it into its own database (see
 * docs/command-center.md).
 *
 * <ul>
 * <li>10,000 orders over the last 7 days, about 40,000 order events</li>
 * <li>all Delivered or Cancelled apart from 5 open ones</li>
 * <li>accounts perf_staff, perf_customer1..20 and perf_driver1..10, password
 * {@value SeedWriter#PASSWORD}</li>
 * </ul>
 * Does nothing if perf_customer1 already exists.
 */
@Component
@Profile ( "perf" )
public class PerfSeeder {

    private static final Logger LOG = LoggerFactory.getLogger( PerfSeeder.class );

    private final SeedWriter writer;

    /**
     * @param writer
     *            writes the rows
     */
    public PerfSeeder ( final SeedWriter writer ) {
        this.writer = writer;
    }

    /** Seeds once the app (and its menu) is ready. */
    @EventListener ( ApplicationReadyEvent.class )
    @Order ( 10 )
    public void seed () {
        if ( writer.userExists( "perf_customer1" ) ) {
            LOG.info( "Perf seed already loaded (perf_customer1 exists) - skipping." );
            return;
        }
        final long start = System.currentTimeMillis();
        writer.seed( "perf", Collections.nCopies( 20, null ), 10, SeedPlan.PERF, LocalDateTime.now() )
                .log( "perf", System.currentTimeMillis() - start );
    }
}
