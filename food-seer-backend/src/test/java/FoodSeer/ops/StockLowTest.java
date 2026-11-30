package FoodSeer.ops;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import FoodSeer.entity.Food;
import FoodSeer.live.OutboxWriter;
import FoodSeer.repositories.FoodRepository;
import FoodSeer.service.StockService;

/**
 * stock.low is sent once per threshold crossing, and again only after a
 * restock above the threshold and a second crossing. Threshold 10.
 */
class StockLowTest {

    private FoodRepository foods;
    private OutboxWriter   outbox;
    private StockService   stock;
    private Food           curry;

    @BeforeEach
    void setUp () {
        foods = mock( FoodRepository.class );
        outbox = mock( OutboxWriter.class );
        stock = new StockService( foods, new StockAlerts( outbox, new OpsProperties( 45, 10, 10, 20, 8 ) ) );
        curry = new Food( "CURRY", 12, 9, new ArrayList<>() );
        curry.setId( 7L );
        when( foods.findByIdForUpdate( 7L ) ).thenReturn( Optional.of( curry ) );
    }

    private void order ( final int units ) {
        stock.reserve( Collections.nCopies( units, 7L ) );
    }

    private int sent () {
        return org.mockito.Mockito.mockingDetails( outbox ).getInvocations().size();
    }

    @Test
    void firesOncePerCrossingAndAgainAfterARestock () {
        order( 1 ); // 12 -> 11: still at or above 10
        assertEquals( 0, sent() );

        order( 2 ); // 11 -> 9: crosses
        assertEquals( 1, sent() );

        order( 1 ); // 9 -> 8: already below, no repeat
        order( 3 ); // 8 -> 5
        assertEquals( 1, sent(), "one message per crossing, not one per order" );

        curry.setAmount( 15 ); // staff restock (FoodService.updateFood sets the amount)
        order( 5 ); // 15 -> 10: exactly at the threshold is not low
        assertEquals( 1, sent() );

        order( 1 ); // 10 -> 9: second crossing
        assertEquals( 2, sent() );
    }

    @Test
    void aRestockThatStaysBelowTheThresholdDoesNotRearm () {
        order( 3 ); // 12 -> 9
        curry.setAmount( 9 ); // topped up to 9, still below 10
        order( 1 ); // 9 -> 8
        assertEquals( 1, sent() );
    }

    @Test
    void messageGoesToStaffAndAdminWithTheNewAmount () {
        order( 4 ); // 12 -> 8

        @SuppressWarnings ( "unchecked" )
        final ArgumentCaptor<Map<String, ?>> payload = ArgumentCaptor.forClass( Map.class );
        verify( outbox, times( 1 ) ).write( eq( "stock.low" ), payload.capture(), isNull(), eq( List.of() ),
                eq( List.of( "STAFF", "ADMIN" ) ) );
        assertEquals( Map.of( "foodId", 7L, "foodName", "CURRY", "amount", 8, "threshold", 10 ), payload.getValue() );
    }

    @Test
    void aFoodThatStartsBelowNeverFires () {
        curry.setAmount( 5 );
        order( 1 );
        verify( outbox, times( 0 ) ).write( any(), anyMap(), any(), any(), any() );
    }
}
