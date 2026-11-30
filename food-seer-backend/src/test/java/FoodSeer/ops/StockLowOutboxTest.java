package FoodSeer.ops;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import com.fasterxml.jackson.databind.ObjectMapper;

import FoodSeer.dto.NewOrderRequest;
import FoodSeer.entity.Food;
import FoodSeer.entity.OutboxEvent;
import FoodSeer.entity.User;
import FoodSeer.repositories.FoodRepository;
import FoodSeer.repositories.OrderEventRepository;
import FoodSeer.repositories.OrderRepository;
import FoodSeer.repositories.OutboxEventRepository;
import FoodSeer.repositories.UserRepository;
import FoodSeer.service.FoodService;
import FoodSeer.service.OrderService;

/**
 * End to end through the real order service: placing orders writes
 * stock.low to the outbox in the order's own transaction, once per crossing,
 * and again after a staff restock (threshold 10 by default).
 */
@SpringBootTest
class StockLowOutboxTest {

    @Autowired
    private OrderService          orderService;
    @Autowired
    private FoodService           foodService;
    @Autowired
    private OrderRepository       orderRepository;
    @Autowired
    private OrderEventRepository  events;
    @Autowired
    private OutboxEventRepository outbox;
    @Autowired
    private FoodRepository        foodRepository;
    @Autowired
    private UserRepository        userRepository;
    @Autowired
    private ObjectMapper          json;

    private final List<Long> orderIds = new ArrayList<>();
    private Food             food;

    @BeforeEach
    void setUp () {
        userRepository.save( User.builder().username( "stocklow_customer" ).email( "stocklow@example.test" )
                .password( "x" ).role( "ROLE_CUSTOMER" ).build() );
        food = foodRepository.save( new Food( "STOCKLOW DAL", 11, 4, new ArrayList<>() ) );
    }

    @AfterEach
    void tearDown () {
        SecurityContextHolder.clearContext();
        outbox.deleteAll( stockLow() );
        orderIds.forEach( id -> {
            outbox.deleteAll( outbox.findByOrderIdOrderByIdAsc( id ) );
            events.deleteAll( events.findByOrderIdOrderByIdAsc( id ) );
        } );
        orderRepository.deleteAllById( orderIds );
        foodRepository.delete( food );
        userRepository.findByUsername( "stocklow_customer" ).ifPresent( userRepository::delete );
    }

    private List<OutboxEvent> stockLow () {
        return outbox.findAll().stream().filter( e -> StockAlerts.STOCK_LOW.equals( e.getType() ) ).filter( e -> {
            try {
                return json.readTree( e.getPayload() ).get( "foodId" ).asLong() == food.getId();
            }
            catch ( final Exception ex ) {
                return false;
            }
        } ).toList();
    }

    private void place ( final int units ) {
        SecurityContextHolder.getContext().setAuthentication( new UsernamePasswordAuthenticationToken(
                "stocklow_customer", null, List.of( new SimpleGrantedAuthority( "ROLE_CUSTOMER" ) ) ) );
        final List<Long> ids = new ArrayList<>();
        for ( int i = 0; i < units; i++ ) {
            ids.add( food.getId() );
        }
        orderIds.add( orderService.createOrder( NewOrderRequest.of( "Stock low", ids ) ).getId() );
    }

    @Test
    void crossingsWriteStockLowForStaffAndAdmin () throws Exception {
        place( 1 ); // 11 -> 10
        assertEquals( 0, stockLow().size() );
        place( 1 ); // 10 -> 9
        place( 2 ); // 9 -> 7
        assertEquals( 1, stockLow().size() );

        final OutboxEvent first = stockLow().get( 0 );
        assertEquals( List.of( "STAFF", "ADMIN" ), first.getTargetRoles() );
        assertEquals( List.of(), first.getTargetUsers() );
        assertEquals( 9, json.readTree( first.getPayload() ).get( "amount" ).asInt() );

        foodService.updateFood( "STOCKLOW DAL", 20, 4, List.of(), null ); // restock
        place( 11 ); // 20 -> 9
        assertEquals( 2, stockLow().size() );
    }
}
