package FoodSeer.seed;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import FoodSeer.seed.SeedPlan.Customer;
import FoodSeer.seed.SeedPlan.Event;
import FoodSeer.seed.SeedPlan.FoodRef;
import FoodSeer.seed.SeedPlan.SeedOrder;

/** The seed generator, without a database. */
class SeedPlanTest {

    private static final LocalDateTime NOW = LocalDateTime.of( 2026, 11, 30, 19, 15 );

    private static List<FoodRef> menu () {
        final List<FoodRef> foods = new ArrayList<>();
        for ( int i = 1; i <= 31; i++ ) {
            foods.add( new FoodRef( i, "FOOD " + i, 5 + i % 7, 400, i % 4 == 0 ? "PEANUTS" : null ) );
        }
        return foods;
    }

    private static final List<Customer> CUSTOMERS = List.of( new Customer( 1, "c1", null ),
            new Customer( 2, "c2", "PEANUTS" ), new Customer( 3, "c3", null ) );
    private static final List<String>   DRIVERS   = List.of( "d1", "d2" );

    private static List<SeedOrder> demo () {
        return SeedPlan.generate( SeedPlan.DEMO, SeedPlan.SEED, NOW, menu(), CUSTOMERS, DRIVERS, "staff" );
    }

    private static Event last ( final SeedOrder o ) {
        return o.events().get( o.events().size() - 1 );
    }

    @Test
    void sameSeedSameOrders () {
        assertEquals( demo(), demo() );
    }

    @Test
    void demoHas150To300OrdersOnEachFullDayAndSomeToday () {
        final Map<LocalDate, Long> perDay = demo().stream().filter( SeedOrder::finished )
                .collect( Collectors.groupingBy( o -> o.placedAt().toLocalDate(), Collectors.counting() ) );
        for ( int d = 1; d <= 7; d++ ) {
            final long n = perDay.getOrDefault( NOW.toLocalDate().minusDays( d ), 0L );
            assertTrue( n >= 150 && n <= 300, "day -" + d + " has " + n );
        }
        assertTrue( perDay.getOrDefault( NOW.toLocalDate(), 0L ) > 50, "earlier today has orders" );
        assertFalse( perDay.containsKey( NOW.toLocalDate().minusDays( 8 ) ) );
    }

    @Test
    void lunchAndDinnerArePeaks () {
        final Map<Integer, Long> perHour = demo().stream()
                .collect( Collectors.groupingBy( o -> o.placedAt().getHour(), Collectors.counting() ) );
        final long lunch = perHour.getOrDefault( 12, 0L );
        final long dinner = perHour.getOrDefault( 18, 0L );
        final long afternoon = perHour.getOrDefault( 15, 0L );
        final long night = perHour.getOrDefault( 3, 0L );
        assertTrue( lunch > 2 * afternoon && dinner > 2 * afternoon, perHour.toString() );
        assertTrue( afternoon > night, perHour.toString() );
    }

    @Test
    void pastOrdersAreFinishedWithBelievableTimelines () {
        final List<SeedOrder> orders = demo();
        long late = 0;
        long delivered = 0;
        long cancelled = 0;
        for ( final SeedOrder o : orders ) {
            assertEquals( "PLACED", o.events().get( 0 ).type() );
            for ( int i = 1; i < o.events().size(); i++ ) {
                assertFalse( o.events().get( i ).at().isBefore( o.events().get( i - 1 ).at() ), "in order" );
            }
            assertTrue( last( o ).at().isBefore( NOW ), "nothing in the future" );
            assertEquals( o.status(), last( o ).to(), "status matches the timeline" );
            if ( "DELIVERED".equals( o.status() ) ) {
                delivered++;
                if ( Duration.between( o.placedAt(), last( o ).at() ).toMinutes() > 45 ) {
                    late++;
                }
                if ( o.customer().restrictions() != null ) {
                    assertEquals( 2, o.events().stream().filter( e -> e.type().equals( "ALLERGY_ACKNOWLEDGED" ) )
                            .count(), "both hand-offs before pick-up" );
                }
            }
            if ( "CANCELLED".equals( o.status() ) ) {
                cancelled++;
            }
            assertEquals( o.itemsTotal().add( o.deliveryCost() ), o.cost() );
        }
        assertTrue( late > delivered / 20 && late < delivered / 4, late + " late of " + delivered );
        assertTrue( cancelled > orders.size() / 40 && cancelled < orders.size() / 8, cancelled + " cancelled" );
    }

    @Test
    void openOrdersFillTheBoard () {
        final List<SeedOrder> open = demo().stream().filter( o -> !o.finished() ).toList();
        assertEquals( 8, open.size() );
        final Map<String, Long> byStatus = open.stream()
                .collect( Collectors.groupingBy( SeedOrder::status, Collectors.counting() ) );
        assertEquals( Map.of( "PLACED", 3L, "CLAIMED", 3L, "PICKED_UP", 2L ), byStatus );
        for ( final SeedOrder o : open ) {
            final long age = Duration.between( o.placedAt(), NOW ).toMinutes();
            assertTrue( age >= 1 && age < 30, "age " + age );
            assertEquals( "PLACED".equals( o.status() ), o.driver() == null );
        }
        assertTrue( open.stream().anyMatch( o -> Duration.between( o.placedAt(), NOW ).toMinutes() >= 20 ),
                "some are past red" );
    }

    @Test
    void perfHasTenThousandOrdersAndAboutFortyThousandEvents () {
        final List<SeedOrder> orders = SeedPlan.generate( SeedPlan.PERF, SeedPlan.SEED, NOW, menu(),
                List.of( new Customer( 1, "p1", null ), new Customer( 2, "p2", null ) ), DRIVERS, "staff" );
        assertEquals( 10_000, orders.size() );
        final long events = orders.stream().mapToLong( o -> o.events().size() ).sum();
        assertTrue( events > 37_000 && events < 41_000, events + " events" );
        assertEquals( 5, orders.stream().filter( o -> !o.finished() ).count() );
        final LocalDate first = orders.stream().map( o -> o.placedAt().toLocalDate() ).min( LocalDate::compareTo )
                .orElseThrow();
        assertEquals( NOW.toLocalDate().minusDays( 6 ), first );
        assertTrue( orders.stream().allMatch( o -> last( o ).at().isBefore( NOW ) ) );
    }

    @Test
    void topDishesAreSkewedSoTheTopFiveIsClear () {
        final Map<Long, Long> counts = demo().stream().flatMap( o -> o.lines().stream() )
                .collect( Collectors.groupingBy( FoodRef::id, Collectors.counting() ) );
        assertTrue( counts.get( 1L ) > 2 * counts.getOrDefault( 25L, 0L ), counts.toString() );
        assertTrue( counts.size() > 10, "most of the menu sells" );
    }
}
