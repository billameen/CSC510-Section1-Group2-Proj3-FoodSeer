package FoodSeer.seed;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

import FoodSeer.service.OrderPricing;

/**
 * Builds the rows for the demo and perf seeds, in memory, without touching
 * the database. Everything comes from one {@link Random} with a fixed seed and
 * is placed relative to the given "now" (server time, in the JVM's zone, the
 * same zone the app writes order_events in), so two runs from the same now
 * give the same orders.
 *
 * <p>
 * Order volume follows the hour of day, with a lunch peak (12–13) and a
 * dinner peak (18–19). Stage times are drawn per order and run a little
 * slower at the peaks; about one in ten orders runs late, and a few are
 * cancelled at a random stage. Every order in the past is finished
 * (Delivered or Cancelled); a handful of open orders are added in the last
 * half hour so the ticket board isn't empty.
 * </p>
 */
public final class SeedPlan {

    /** Relative order volume per hour of day. Peaks at 12–13 and 18–19. */
    static final int[] HOUR_WEIGHTS = { 1, 1, 1, 1, 1, 1, 1, 3, 3, 3, 4, 8, 14, 12, 5, 5, 5, 9, 14, 12, 7, 4, 2,
            2 };

    /** A menu item as the seed needs it. */
    public record FoodRef ( long id, String name, int price, Integer calories, String allergens ) {
    }

    /** A seeded customer. */
    public record Customer ( long id, String username, String restrictions ) {
    }

    /** One order_events row. from/to are OrderStatus names. */
    public record Event ( String type, String from, String to, LocalDateTime at, String actor, String role ) {
    }

    /**
     * One seeded order. Status is an OrderStatus name.
     *
     * @param customer
     *            who placed it
     * @param placedAt
     *            when
     * @param status
     *            its current status
     * @param driver
     *            the driver once claimed, else null
     * @param itemsTotal
     *            sum of line prices
     * @param deliveryCost
     *            the delivery fee
     * @param lines
     *            one entry per unit ordered
     * @param events
     *            its timeline, oldest first
     */
    public record SeedOrder ( Customer customer, LocalDateTime placedAt, String status, String driver,
            BigDecimal itemsTotal, BigDecimal deliveryCost, List<FoodRef> lines, List<Event> events ) {

        /** @return items + delivery, like OrderServiceImpl */
        public BigDecimal cost () {
            return itemsTotal.add( deliveryCost );
        }

        /** @return true for Delivered or Cancelled */
        public boolean finished () {
            return "DELIVERED".equals( status ) || "CANCELLED".equals( status );
        }
    }

    /**
     * How much to generate.
     *
     * @param daysBack
     *            whole days before today to fill (today is always filled up
     *            to now)
     * @param minPerDay
     *            fewest orders on a full day (ignored when totalOrders is set)
     * @param maxPerDay
     *            most orders on a full day (ignored when totalOrders is set)
     * @param totalOrders
     *            if above 0, exactly this many finished orders over the whole
     *            range instead of a per-day count
     * @param openOrders
     *            open orders to leave on the board
     * @param cancelRate
     *            share of finished orders that are cancelled
     * @param lateRate
     *            share of delivered orders slowed past the on-time target
     */
    public record Spec ( int daysBack, int minPerDay, int maxPerDay, int totalOrders, int openOrders,
            double cancelRate, double lateRate ) {
    }

    /** The last 7 days plus earlier today, 150–300 orders a day. */
    public static final Spec DEMO = new Spec( 7, 150, 300, 0, 8, 0.06, 0.10 );

    /** 10,000 orders over the last 7 days (today and the 6 before), almost all finished. */
    public static final Spec PERF = new Spec( 6, 0, 0, 10_000, 5, 0.06, 0.10 );

    /** The fixed random seed, so runs match. */
    public static final long SEED = 510L;

    private final Random         rnd;
    private final LocalDateTime  now;
    private final List<FoodRef>  foods;
    private final List<Customer> customers;
    private final List<String>   drivers;
    private final String         staff;

    private SeedPlan ( final long seed, final LocalDateTime now, final List<FoodRef> foods,
            final List<Customer> customers, final List<String> drivers, final String staff ) {
        if ( foods.isEmpty() || customers.isEmpty() || drivers.isEmpty() ) {
            throw new IllegalArgumentException( "The seed needs at least one food, customer and driver." );
        }
        this.rnd = new Random( seed );
        this.now = now;
        this.foods = foods;
        this.customers = customers;
        this.drivers = drivers;
        this.staff = staff;
    }

    /**
     * @param spec
     *            how much
     * @param seed
     *            random seed
     * @param now
     *            the current time, server zone
     * @param foods
     *            the menu
     * @param customers
     *            who orders
     * @param drivers
     *            who delivers
     * @param staff
     *            the staff member who cancels and acknowledges hand-offs
     * @return the orders, oldest first, open ones last
     */
    public static List<SeedOrder> generate ( final Spec spec, final long seed, final LocalDateTime now,
            final List<FoodRef> foods, final List<Customer> customers, final List<String> drivers,
            final String staff ) {
        return new SeedPlan( seed, now, foods, customers, drivers, staff ).run( spec );
    }

    private List<SeedOrder> run ( final Spec spec ) {
        final List<SeedOrder> orders = new ArrayList<>();
        final LocalDate today = now.toLocalDate();
        if ( spec.totalOrders() > 0 ) {
            // Spread exactly totalOrders over [first day, now - 2h], so every one is finished.
            final LocalDateTime start = today.minusDays( spec.daysBack() ).atStartOfDay();
            final LocalDateTime end = now.minusHours( 2 );
            final List<LocalDateTime> hours = new ArrayList<>();
            for ( LocalDateTime h = start; h.isBefore( end ); h = h.plusHours( 1 ) ) {
                hours.add( h );
            }
            final int[] cumulative = new int[hours.size()];
            int sum = 0;
            for ( int i = 0; i < hours.size(); i++ ) {
                sum += HOUR_WEIGHTS[hours.get( i ).getHour()];
                cumulative[i] = sum;
            }
            for ( int n = 0; n < spec.totalOrders() - spec.openOrders(); n++ ) {
                final int pick = rnd.nextInt( sum );
                int i = 0;
                while ( cumulative[i] <= pick ) {
                    i++;
                }
                LocalDateTime placed = hours.get( i ).plusSeconds( rnd.nextInt( 3600 ) );
                if ( placed.isAfter( end ) ) {
                    placed = end.minusSeconds( rnd.nextInt( 3600 ) );
                }
                orders.add( finishedOrder( placed, spec ) );
            }
        }
        else {
            for ( int d = spec.daysBack(); d >= 0; d-- ) {
                final LocalDate day = today.minusDays( d );
                final int count = spec.minPerDay() + rnd.nextInt( spec.maxPerDay() - spec.minPerDay() + 1 );
                for ( int n = 0; n < count; n++ ) {
                    final LocalDateTime placed = day.atTime( weightedHour(), rnd.nextInt( 60 ), rnd.nextInt( 60 ) );
                    final SeedOrder order = finishedOrder( placed, spec );
                    // Today stops at now: keep only orders whose whole timeline is in the past.
                    if ( order.events().get( order.events().size() - 1 ).at().isBefore( now ) ) {
                        orders.add( order );
                    }
                }
            }
        }
        orders.sort( Comparator.comparing( SeedOrder::placedAt ) );
        orders.addAll( openOrders( spec.openOrders() ) );
        return orders;
    }

    private int weightedHour () {
        int total = 0;
        for ( final int w : HOUR_WEIGHTS ) {
            total += w;
        }
        int pick = rnd.nextInt( total );
        for ( int h = 0; h < 24; h++ ) {
            pick -= HOUR_WEIGHTS[h];
            if ( pick < 0 ) {
                return h;
            }
        }
        return 23;
    }

    private static boolean peak ( final LocalDateTime t ) {
        return HOUR_WEIGHTS[t.getHour()] >= 12;
    }

    private int between ( final int low, final int high ) {
        return low + rnd.nextInt( high - low + 1 );
    }

    private Duration minutes ( final int low, final int high ) {
        return Duration.ofSeconds( between( low * 60, high * 60 ) );
    }

    /** Items, customer and driver for a new order. */
    private Draft draft ( final LocalDateTime placed ) {
        final Customer customer = customers.get( rnd.nextInt( customers.size() ) );
        final List<FoodRef> lines = new ArrayList<>();
        final int units = 1 + rnd.nextInt( rnd.nextInt( 4 ) == 0 ? 4 : 2 );
        for ( int u = 0; u < units; u++ ) {
            // Earlier menu items are ordered more often, so there is a clear top 5.
            final int i = Math.min( foods.size() - 1, (int) Math.floor( Math.abs( rnd.nextGaussian() ) * foods.size() / 3.0 ) );
            lines.add( foods.get( i ) );
        }
        BigDecimal items = BigDecimal.ZERO;
        for ( final FoodRef f : lines ) {
            items = items.add( BigDecimal.valueOf( f.price() ) );
        }
        items = items.setScale( 2 );
        return new Draft( customer, placed, lines, items, OrderPricing.deliveryCost( items ),
                drivers.get( rnd.nextInt( drivers.size() ) ) );
    }

    private record Draft ( Customer customer, LocalDateTime placed, List<FoodRef> lines, BigDecimal items,
            BigDecimal delivery, String driver ) {

        boolean allergic () {
            return customer.restrictions() != null && !customer.restrictions().isBlank();
        }
    }

    /** A Delivered or Cancelled order with a believable timeline. */
    private SeedOrder finishedOrder ( final LocalDateTime placed, final Spec spec ) {
        final Draft d = draft( placed );
        final List<Event> ev = new ArrayList<>();
        ev.add( new Event( "PLACED", null, "PLACED", placed, d.customer().username(), "CUSTOMER" ) );

        // Stage times, a little slower at the peaks.
        final int rush = peak( placed ) ? 3 : 0;
        final LocalDateTime claimed = placed.plus( minutes( 1, 6 + rush ) );
        final LocalDateTime pickedUp = claimed.plus( minutes( 8, 18 + rush ) );
        Duration ride = minutes( 8, 20 );
        if ( rnd.nextDouble() < spec.lateRate() ) {
            ride = ride.plus( minutes( 15, 35 ) );
        }
        final LocalDateTime delivered = pickedUp.plus( ride );

        if ( rnd.nextDouble() < spec.cancelRate() ) {
            // Cancelled at a random stage.
            final int stage = rnd.nextInt( 3 );
            if ( stage == 0 ) {
                ev.add( new Event( "CANCELLED", "PLACED", "CANCELLED", placed.plus( minutes( 1, 5 ) ),
                        d.customer().username(), "CUSTOMER" ) );
                return order( d, "CANCELLED", null, ev );
            }
            ev.add( new Event( "CLAIMED", "PLACED", "CLAIMED", claimed, d.driver(), "DRIVER" ) );
            if ( stage == 1 ) {
                ev.add( new Event( "CANCELLED", "CLAIMED", "CANCELLED", claimed.plus( minutes( 2, 8 ) ), staff,
                        "STAFF" ) );
                return order( d, "CANCELLED", d.driver(), ev );
            }
            acknowledgments( d, claimed, pickedUp, "CLAIMED", ev );
            ev.add( new Event( "PICKED_UP", "CLAIMED", "PICKED_UP", pickedUp, d.driver(), "DRIVER" ) );
            ev.add( new Event( "CANCELLED", "PICKED_UP", "CANCELLED", pickedUp.plus( minutes( 3, 10 ) ), staff,
                    "STAFF" ) );
            return order( d, "CANCELLED", d.driver(), ev );
        }

        ev.add( new Event( "CLAIMED", "PLACED", "CLAIMED", claimed, d.driver(), "DRIVER" ) );
        acknowledgments( d, claimed, pickedUp, "CLAIMED", ev );
        ev.add( new Event( "PICKED_UP", "CLAIMED", "PICKED_UP", pickedUp, d.driver(), "DRIVER" ) );
        ev.add( new Event( "DELIVERED", "PICKED_UP", "DELIVERED", delivered, d.driver(), "DRIVER" ) );
        return order( d, "DELIVERED", d.driver(), ev );
    }

    /** An allergic order needs both hand-offs before pick-up (M1/M3 rule). */
    private void acknowledgments ( final Draft d, final LocalDateTime claimed, final LocalDateTime pickedUp,
            final String status, final List<Event> ev ) {
        if ( !d.allergic() ) {
            return;
        }
        ev.add( new Event( "ALLERGY_ACKNOWLEDGED", status, status, claimed.plusSeconds( 60 ), staff, "STAFF" ) );
        ev.add( new Event( "ALLERGY_ACKNOWLEDGED", status, status, pickedUp.minusSeconds( 30 ), d.driver(),
                "DRIVER" ) );
    }

    private static SeedOrder order ( final Draft d, final String status, final String driver, final List<Event> ev ) {
        return new SeedOrder( d.customer(), d.placed(), status, driver, d.items(), d.delivery(), d.lines(),
                List.copyOf( ev ) );
    }

    /**
     * Open orders placed in the last 28 minutes, spread over the three
     * columns, some past the amber and red ages.
     */
    private List<SeedOrder> openOrders ( final int count ) {
        // Ages in minutes and the status to stop at, oldest first.
        final int[] ages = { 27, 24, 21, 16, 13, 9, 6, 2 };
        final String[] stops = { "PICKED_UP", "CLAIMED", "PICKED_UP", "CLAIMED", "PLACED", "CLAIMED", "PLACED",
                "PLACED" };
        final List<SeedOrder> open = new ArrayList<>();
        for ( int i = Math.max( 0, ages.length - count ); i < ages.length; i++ ) {
            final LocalDateTime placed = now.minusMinutes( ages[i] ).minusSeconds( rnd.nextInt( 50 ) );
            final Draft d = draft( placed );
            final List<Event> ev = new ArrayList<>();
            ev.add( new Event( "PLACED", null, "PLACED", placed, d.customer().username(), "CUSTOMER" ) );
            final String stop = stops[i];
            String driver = null;
            if ( !"PLACED".equals( stop ) ) {
                driver = d.driver();
                final LocalDateTime claimed = placed.plusMinutes( 1 ).plusSeconds( rnd.nextInt( 50 ) );
                ev.add( new Event( "CLAIMED", "PLACED", "CLAIMED", claimed, driver, "DRIVER" ) );
                if ( "PICKED_UP".equals( stop ) ) {
                    final LocalDateTime pickedUp = claimed.plusMinutes( 8 + rnd.nextInt( 4 ) );
                    acknowledgments( d, claimed, pickedUp, "CLAIMED", ev );
                    ev.add( new Event( "PICKED_UP", "CLAIMED", "PICKED_UP", pickedUp, driver, "DRIVER" ) );
                }
                else if ( d.allergic() ) {
                    // Staff have acknowledged, the driver hasn't yet.
                    ev.add( new Event( "ALLERGY_ACKNOWLEDGED", "CLAIMED", "CLAIMED", claimed.plusSeconds( 40 ), staff,
                            "STAFF" ) );
                }
            }
            open.add( order( d, stop, driver, ev ) );
        }
        return open;
    }
}
