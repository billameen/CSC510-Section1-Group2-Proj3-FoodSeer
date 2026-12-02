package FoodSeer.ops;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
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

import FoodSeer.dto.NewOrderRequest;
import FoodSeer.dto.OpsBoardDto;
import FoodSeer.dto.OpsBoardDto.Item;
import FoodSeer.dto.OpsBoardDto.Ticket;
import FoodSeer.entity.DriverStats;
import FoodSeer.entity.Food;
import FoodSeer.entity.User;
import FoodSeer.repositories.AllergyAcknowledgmentRepository;
import FoodSeer.repositories.DriverStatsRepository;
import FoodSeer.repositories.FoodRepository;
import FoodSeer.repositories.OrderEventRepository;
import FoodSeer.repositories.OrderRepository;
import FoodSeer.repositories.OutboxEventRepository;
import FoodSeer.repositories.UserRepository;
import FoodSeer.service.AllergyHandoffService;
import FoodSeer.service.OrderService;

/**
 * The ticket board lists open orders with items, driver, allergy flag and
 * hand-off state. The database is shared, so it only looks at its own tickets.
 */
@SpringBootTest
class OpsBoardTest {

    @Autowired
    private OpsService                      opsService;
    @Autowired
    private OrderService                    orderService;
    @Autowired
    private AllergyHandoffService           handoff;
    @Autowired
    private OrderRepository                 orderRepository;
    @Autowired
    private OrderEventRepository            events;
    @Autowired
    private OutboxEventRepository           outbox;
    @Autowired
    private AllergyAcknowledgmentRepository acknowledgments;
    @Autowired
    private FoodRepository                  foodRepository;
    @Autowired
    private UserRepository                  userRepository;
    @Autowired
    private DriverStatsRepository           driverStatsRepository;

    private final List<Long> orderIds = new ArrayList<>();
    private Food             satay;
    private Food             rice;

    @BeforeEach
    void setUp () {
        userRepository.save( User.builder().username( "board_allergic" ).email( "board_a@example.test" )
                .password( "x" ).role( "ROLE_CUSTOMER" ).dietaryRestrictions( "PEANUTS" ).build() );
        userRepository.save( User.builder().username( "board_plain" ).email( "board_p@example.test" )
                .password( "x" ).role( "ROLE_CUSTOMER" ).build() );
        userRepository.save( User.builder().username( "board_driver" ).email( "board_d@example.test" )
                .password( "x" ).role( "ROLE_DRIVER" ).build() );
        userRepository.save( User.builder().username( "board_staff" ).email( "board_s@example.test" )
                .password( "x" ).role( "ROLE_STAFF" ).build() );
        final DriverStats stats = new DriverStats();
        stats.setUsername( "board_driver" );
        driverStatsRepository.save( stats );
        satay = foodRepository.save( new Food( "BOARD SATAY", 20, 5, new ArrayList<>( List.of( "PEANUTS" ) ) ) );
        rice = foodRepository.save( new Food( "BOARD RICE", 20, 2, new ArrayList<>() ) );
    }

    @AfterEach
    void tearDown () {
        SecurityContextHolder.clearContext();
        orderIds.forEach( id -> {
            outbox.deleteAll( outbox.findByOrderIdOrderByIdAsc( id ) );
            events.deleteAll( events.findByOrderIdOrderByIdAsc( id ) );
        } );
        acknowledgments.deleteAll( acknowledgments.findByOrderIdIn( orderIds ) );
        orderRepository.deleteAllById( orderIds );
        foodRepository.delete( satay );
        foodRepository.delete( rice );
        driverStatsRepository.findByUsername( "board_driver" ).ifPresent( driverStatsRepository::delete );
        for ( final String name : new String[] { "board_allergic", "board_plain", "board_driver", "board_staff" } ) {
            userRepository.findByUsername( name ).ifPresent( userRepository::delete );
        }
    }

    private static void signInAs ( final String name, final String role ) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken( name, null, List.of( new SimpleGrantedAuthority( role ) ) ) );
    }

    private Long place ( final String customer, final Long... foodIds ) {
        signInAs( customer, "ROLE_CUSTOMER" );
        final Long id = orderService.createOrder( NewOrderRequest.of( "Board", List.of( foodIds ) ) ).getId();
        orderIds.add( id );
        return id;
    }

    private List<Ticket> mine ( final OpsBoardDto board ) {
        return board.tickets().stream().filter( t -> orderIds.contains( t.id() ) ).toList();
    }

    @Test
    void openOrdersAppearOldestFirstWithItemsDriverAndHandoff () {
        final Long first = place( "board_allergic", satay.getId(), satay.getId(), rice.getId() );
        final Long second = place( "board_plain", rice.getId() );
        final Long delivered = place( "board_plain", rice.getId() );

        signInAs( "board_driver", "ROLE_DRIVER" );
        orderService.claimOrder( first );
        signInAs( "board_staff", "ROLE_STAFF" );
        handoff.acknowledge( first, "STAFF" );
        signInAs( "board_driver", "ROLE_DRIVER" );
        orderService.claimOrder( delivered );
        orderService.updateOrder( delivered, "board_driver", "Picked Up" );
        orderService.updateOrder( delivered, "board_driver", "Delivered" );

        final OpsBoardDto board = opsService.board( LocalDateTime.now().plusMinutes( 5 ) );
        final List<Ticket> tickets = mine( board );

        assertEquals( List.of( first, second ), tickets.stream().map( Ticket::id ).toList(),
                "open orders only, oldest first" );

        final Ticket a = tickets.get( 0 );
        assertEquals( "Claimed", a.status() );
        assertEquals( "board_driver", a.driverUsername() );
        assertEquals( List.of( new Item( "BOARD SATAY", 2 ), new Item( "BOARD RICE", 1 ) ), a.items() );
        assertTrue( a.allergy() );
        assertEquals( "PEANUTS", a.allergyRestrictions() );
        assertTrue( a.staffAcknowledged() );
        assertFalse( a.driverAcknowledged() );
        assertTrue( a.ageSeconds() >= 299, "age is measured from placement" );

        final Ticket b = tickets.get( 1 );
        assertEquals( "Placed", b.status() );
        assertNull( b.driverUsername() );
        assertFalse( b.allergy() );
        assertNull( b.allergyRestrictions() );

        assertTrue( board.counts().get( "Claimed" ) >= 1 );
        assertTrue( board.counts().get( "Placed" ) >= 1 );
        assertEquals( List.of( "Placed", "Claimed", "Picked Up" ), List.copyOf( board.counts().keySet() ) );
    }
}
