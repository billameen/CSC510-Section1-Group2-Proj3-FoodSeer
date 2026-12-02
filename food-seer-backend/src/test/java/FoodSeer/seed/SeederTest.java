package FoodSeer.seed;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import FoodSeer.ops.OpsProperties;
import FoodSeer.seed.SeedPlan.FoodRef;

/** The demo and perf seeders: when they run, and what the demo does to stock. */
class SeederTest {

    private static final OpsProperties OPS = new OpsProperties( 45, 10, 10, 20, 5 );

    private static List<FoodRef> menu ( final int size ) {
        final List<FoodRef> foods = new ArrayList<>();
        for ( int i = 1; i <= size; i++ ) {
            foods.add( new FoodRef( i, "FOOD " + i, 5, 300, null ) );
        }
        return foods;
    }

    @Test
    void demoSeedsOnceThenSetsStockAroundTheThreshold () {
        final SeedWriter writer = mock( SeedWriter.class );
        when( writer.userExists( "demo_customer1" ) ).thenReturn( false );
        when( writer.seed( anyString(), anyList(), anyInt(), any(), any() ) )
                .thenReturn( new SeedWriter.Result( 1500, 7000, 6, 4 ) );
        when( writer.menu() ).thenReturn( menu( 31 ) );

        new DemoSeeder( writer, OPS ).seed();

        verify( writer ).seed( eq( "demo" ), eq( DemoSeeder.CUSTOMERS ), eq( 4 ), eq( SeedPlan.DEMO ), any() );
        verify( writer ).setAmounts( DemoSeeder.lowStock( menu( 31 ), 10 ) );
    }

    @Test
    void demoSkipsWhenAlreadyLoaded () {
        final SeedWriter writer = mock( SeedWriter.class );
        when( writer.userExists( "demo_customer1" ) ).thenReturn( true );

        new DemoSeeder( writer, OPS ).seed();

        verify( writer, never() ).seed( anyString(), anyList(), anyInt(), any(), any() );
        verify( writer, never() ).setAmounts( anyMap() );
    }

    @Test
    void perfSeedsTenThousandOnceAndSkipsAfter () {
        final SeedWriter writer = mock( SeedWriter.class );
        when( writer.userExists( "perf_customer1" ) ).thenReturn( false );
        when( writer.seed( anyString(), anyList(), anyInt(), any(), any() ) )
                .thenReturn( new SeedWriter.Result( 10_000, 39_408, 20, 10 ) );

        new PerfSeeder( writer ).seed();
        verify( writer ).seed( eq( "perf" ), anyList(), eq( 10 ), eq( SeedPlan.PERF ), any() );

        final SeedWriter loaded = mock( SeedWriter.class );
        when( loaded.userExists( "perf_customer1" ) ).thenReturn( true );
        new PerfSeeder( loaded ).seed();
        verify( loaded, never() ).seed( anyString(), anyList(), anyInt(), any(), any() );
    }

    @Test
    void lowStockPutsTwoBelowAndThreeJustAboveTheThreshold () {
        final Map<Long, Integer> expected = new LinkedHashMap<>();
        // Skips the first five (the best sellers), so they don't run out mid-demo.
        expected.put( 6L, 4 );
        expected.put( 7L, 7 );
        expected.put( 8L, 11 );
        expected.put( 9L, 11 );
        expected.put( 10L, 12 );
        assertEquals( expected, DemoSeeder.lowStock( menu( 31 ), 10 ) );
    }

    @Test
    void lowStockCopesWithASmallMenuAndALowThreshold () {
        assertEquals( Map.of( 6L, 1, 7L, 1 ), DemoSeeder.lowStock( menu( 7 ), 2 ) );
        assertEquals( Map.of(), DemoSeeder.lowStock( menu( 3 ), 10 ) );
    }
}
