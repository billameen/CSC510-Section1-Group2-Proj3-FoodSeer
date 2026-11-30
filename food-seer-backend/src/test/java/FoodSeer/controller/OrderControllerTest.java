package FoodSeer.controller;

import FoodSeer.constant.OrderStatus;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import FoodSeer.TestUtils;
import FoodSeer.dto.InventoryDto;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import FoodSeer.dto.NewOrderRequest;
import FoodSeer.dto.OrderDto;
import FoodSeer.entity.Food;
import FoodSeer.entity.User;
import FoodSeer.entity.DriverStats;
import FoodSeer.repositories.FoodRepository;
// needed so setUp() below can clear meal_logs before deleting users, avoiding an FK-constraint failure
import FoodSeer.repositories.MealLogRepository;
import FoodSeer.repositories.OrderRepository;
import FoodSeer.repositories.UserRepository;
import FoodSeer.service.InventoryService;
import FoodSeer.service.OrderService;
import FoodSeer.repositories.DriverStatsRepository;

/**
 * Tests Controller for API endpoints for an Order.
 */
@SpringBootTest
@AutoConfigureMockMvc
class OrderControllerTest {

    /** Mock MVC for testing controller */
    @Autowired
    private MockMvc mvc;

    /** Repository for orders */
    @Autowired
    private OrderRepository orderRepository;

    /** Repository for food items */
    @Autowired
    private FoodRepository foodRepository;

    /** Service for orders */
    @Autowired
    private OrderService orderService;

    /** Service for inventory */
    @Autowired
    private InventoryService inventoryService;

    /** Repository for users */
    @Autowired
    private UserRepository userRepository;

    /** Repository for meal logs */
    // needed to clear meal_logs below before userRepository.deleteAll() runs
    @Autowired
    private MealLogRepository mealLogRepository;

    /** Meal plans reference users too, so they go before users (Milestone 7). */
    @Autowired
    private FoodSeer.repositories.MealPlanRepository mealPlanRepository;
    
    /** Repository for driver stats */
    @Autowired
    private DriverStatsRepository driverStatsRepository;

    /**
     * Sets up test case by clearing repositories and creating sample data.
     */
    @BeforeEach
    public void setUp() throws Exception {
        orderRepository.deleteAll();
        driverStatsRepository.deleteAll();
        // clear meal_logs before users, same reasoning as orders above: its FK blocks user deletion otherwise
        mealLogRepository.deleteAll();
        mealPlanRepository.deleteAll();
        foodRepository.deleteAll();
        userRepository.deleteAll();

        // Create test users that match @WithMockUser usernames
        final User customer = User.builder()
                .username("customer")
                .email("customer@test.com")
                .password("password")
                .role("ROLE_CUSTOMER")
                .build();
        userRepository.save(customer);

        final User staff = User.builder()
                .username("staff")
                .email("staff@test.com")
                .password("password")
                .role("ROLE_STAFF")
                .build();
        userRepository.save(staff);

        final User driver = User.builder()
                .username("driver")
                .email("driver@test.com")
                .password("password")
                .role("ROLE_DRIVER")
                .build();
        userRepository.save(driver);
        final DriverStats driverStats = new DriverStats();
        driverStats.setUsername("driver");
        driverStatsRepository.save(driverStats);

        // Create initial inventory
        final List<Food> foods = new ArrayList<>();
        final Food coffee = new Food("Coffee", 20, 10, List.of("CAFFEINE"));
        final Food matcha = new Food("Matcha", 15, 8, List.of("CAFFEINE"));
        final Food sugar = new Food("Sugar", 25, 3, List.of("GLUCOSE"));
        foods.add(coffee);
        foods.add(matcha);
        foods.add(sugar);

        final InventoryDto inventoryDto = new InventoryDto(1L, foods);
        inventoryService.createInventory(inventoryDto);

        // Add food items to repo
        foodRepository.saveAll(foods);
    }

    @Test
    @Transactional
    @WithMockUser(username = "customer", roles = "CUSTOMER")
    void testGetAndCreateOrder() throws Exception {
        final List<Food> foods = foodRepository.findAll();

        final NewOrderRequest orderDto = NewOrderRequest.of("Order1", TestUtils.foodIds(foods.subList(0, 2))); // use some foods

        final OrderDto savedOrder = placeAsCustomer(orderDto);

        // Changed in Milestone 2: a customer may no longer list every order
        // (that exposed other customers' allergies). Staff/admin only.
        mvc.perform(get("/api/orders"))
                .andExpect(status().isForbidden());

        mvc.perform(get("/api/orders/fulfilledOrders"))
                .andExpect(status().isForbidden());

        // Their own orders come from /my instead.
        mvc.perform(get("/api/orders/my"))
                .andExpect(status().isOk());

        mvc.perform(post("/api/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(TestUtils.asJsonString(orderDto))  // <-- directly send the DTO
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        mvc.perform(get("/api/orders/" + savedOrder.getId()))
                .andExpect(status().isOk());
    }

    // Milestone 3: staff "fulfill" is gone. Placing an order reserves its
    // stock, and delivery is the one step that completes it.
    @Test
    @Transactional
    @WithMockUser(username = "customer", roles = "CUSTOMER")
    void testPlacingAnOrderReservesStock() throws Exception {
        final Food food = foodRepository.findAll().get(0);
        final int before = food.getAmount();

        mvc.perform(post("/api/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Two\",\"foods\":[{\"id\":" + food.getId() + "},{\"id\":" + food.getId() + "}]}"))
                .andExpect(status().isOk());

        assertEquals(before - 2, foodRepository.findById(food.getId()).get().getAmount());
    }

    @Test
    @Transactional
    @WithMockUser(username = "staff", roles = "STAFF")
    void testGetUnfulfilledOrders() throws Exception {
        final List<Food> foods = foodRepository.findAll();
        final NewOrderRequest orderDto = NewOrderRequest.of("Order3", TestUtils.foodIds(foods.subList(1, 3)));

        placeAsCustomer(orderDto);

        mvc.perform(get("/api/orders/unfulfilledOrders"))
                .andExpect(status().isOk());
    }

    /** Extra fields an old client might still send are ignored, not trusted. */
    @Test
    @Transactional
    @WithMockUser(username = "customer", roles = "CUSTOMER")
    void testForgedPriceAndStatusInTheRequestAreIgnored() throws Exception {
        final Food food = foodRepository.findAll().get(0);

        mvc.perform(post("/api/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Forged\",\"cost\":0.01,\"deliveryCost\":0,\"status\":\"Delivered\","
                                + "\"isFulfilled\":true,\"foods\":[{\"id\":" + food.getId() + ",\"price\":0}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("Placed"))
                .andExpect(jsonPath("$.isFulfilled").value(false))
                .andExpect(jsonPath("$.foods[0].price").value(food.getPrice()))
                .andExpect(jsonPath("$.foods[0].foodName").value(food.getFoodName()));
    }

    @Test
    @Transactional
    @WithMockUser(username = "customer", roles = "CUSTOMER")
    void testOrderAboveStockIsRejectedAndReservesNothing() throws Exception {
        final Food food = foodRepository.findAll().get(0);
        final int before = food.getAmount();
        final StringBuilder items = new StringBuilder();
        for (int i = 0; i <= before; i++) {
            items.append(i == 0 ? "" : ",").append("{\"id\":").append(food.getId()).append("}");
        }

        mvc.perform(post("/api/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Too many\",\"foods\":[" + items + "]}"))
                .andExpect(status().isBadRequest());

        assertEquals(before, foodRepository.findById(food.getId()).get().getAmount());
    }

    @Test
    @Transactional
    @WithMockUser(username = "customer", roles = "CUSTOMER")
    void testEmptyOrderIsRejected() throws Exception {
        mvc.perform(post("/api/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Nothing\",\"foods\":[]}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @Transactional
    @WithMockUser(username = "staff", roles = "STAFF")
    void testGetOrder_NotFound() throws Exception {
        mvc.perform(get("/api/orders/999"))
                .andExpect(status().isNotFound());
    }

    // Changed in Milestone 2: a customer can only read their own orders, so a
    // missing id is 403 for them, which doesn't reveal whether it exists.
    @Test
    @Transactional
    @WithMockUser(username = "customer", roles = "CUSTOMER")
    void testGetOrder_NotFoundIsForbiddenForCustomers() throws Exception {
        mvc.perform(get("/api/orders/999"))
                .andExpect(status().isForbidden());
    }

    @Test
    @Transactional
    void testGetMyOrders_Unauthorized() throws Exception {
        // Anonymous is 401 now that /api/orders/** is no longer permitAll (was 403).
        mvc.perform(get("/api/orders/my"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @Transactional
    void testGetMyFulfilledOrders_Unauthorized() throws Exception {
        // Anonymous is 401 now that /api/orders/** is no longer permitAll (was 403).
        mvc.perform(get("/api/orders/my/fulfilled"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @Transactional
    void testGetMyUnfulfilledOrders_Unauthorized() throws Exception {
        // Anonymous is 401 now that /api/orders/** is no longer permitAll (was 403).
        mvc.perform(get("/api/orders/my/unfulfilled"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @Transactional
    @WithMockUser(username = "customer", roles = "CUSTOMER")
    void testGetMyOrders_Success() throws Exception {
        // Create an order for the customer user
        Food food = foodRepository.findAll().get(0);

        NewOrderRequest orderDto = NewOrderRequest.of("MyOrderTest", TestUtils.foodIds(new ArrayList<>(List.of(food))));
        placeAsCustomer(orderDto);

        mvc.perform(get("/api/orders/my"))
                .andExpect(status().isOk());
    }


    @Test
    @Transactional
    @WithMockUser(username = "customer", roles = "CUSTOMER")
    void testGetMyFulfilledOrders_Success() throws Exception {
        // Create order
        Food food = foodRepository.findAll().get(0);

        NewOrderRequest orderDto = NewOrderRequest.of("FulfilledOrderTest", TestUtils.foodIds(new ArrayList<>(List.of(food))));
        OrderDto savedOrder = placeAsCustomer(orderDto);

        // Mark fulfilled
        var entity = orderRepository.findById(savedOrder.getId()).get();
        entity.setStatus(OrderStatus.DELIVERED);
        orderRepository.save(entity);

        mvc.perform(get("/api/orders/my/fulfilled"))
                .andExpect(status().isOk());
    }


    @Test
    @Transactional
    @WithMockUser(username = "customer", roles = "CUSTOMER")
    void testGetMyUnfulfilledOrders_Success() throws Exception {
        // Create order (not fulfilled)
        Food food = foodRepository.findAll().get(0);

        NewOrderRequest orderDto = NewOrderRequest.of("UnfulfilledOrderTest", TestUtils.foodIds(new ArrayList<>(List.of(food))));
        placeAsCustomer(orderDto);

        mvc.perform(get("/api/orders/my/unfulfilled"))
                .andExpect(status().isOk());
    }

    // --- Missing tests added below ---

    @Test
    @Transactional
    @WithMockUser(username = "driver", roles = "DRIVER")
    void testGetAvailableOrders() throws Exception {
        final List<Food> foods = foodRepository.findAll();
        final NewOrderRequest orderDto = NewOrderRequest.of("AvailableOrderTest", TestUtils.foodIds(foods.subList(0, 1)));
        placeAsCustomer(orderDto);

        mvc.perform(get("/api/orders/availableOrders"))
                .andExpect(status().isOk());
    }

    @Test
    @Transactional
    @WithMockUser(username = "driver", roles = "DRIVER")
    void testGetActiveOrders_ForDriver() throws Exception {
        final List<Food> foods = foodRepository.findAll();
        final NewOrderRequest orderDto = NewOrderRequest.of("ActiveOrderTest", TestUtils.foodIds(foods.subList(0, 1)));
        final OrderDto saved = placeAsCustomer(orderDto);
        orderService.claimOrder(saved.getId());

        // Mark order as picked up by driver via service so it appears as active
        orderService.updateOrder(saved.getId(), "driver", "Picked Up");

        mvc.perform(get("/api/orders/activeOrders/driver"))
                .andExpect(status().isOk());
    }

    @Test
    @Transactional
    @WithMockUser(username = "driver", roles = "DRIVER")
    void testUpdateOrderStatus_AsDriver() throws Exception {
        final List<Food> foods = foodRepository.findAll();
        final NewOrderRequest orderDto = NewOrderRequest.of("UpdateStatusTest", TestUtils.foodIds(foods.subList(0, 1)));
        final OrderDto saved = placeAsCustomer(orderDto);
        orderService.claimOrder(saved.getId());

        // Send update payload (username + status)
        String payload = "{\"username\":\"driver\",\"status\":\"Picked Up\"}";

        mvc.perform(post("/api/orders/" + saved.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk());
    }

    /**
     * Places a setup order as the test customer, since only customers can
     * place orders, then restores whoever the test is signed in as.
     */
    private OrderDto placeAsCustomer(final NewOrderRequest request) {
        final var previous = SecurityContextHolder.getContext().getAuthentication();
        try {
            SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("customer",
                    null, List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER"))));
            return orderService.createOrder(request);
        } finally {
            SecurityContextHolder.getContext().setAuthentication(previous);
        }
    }
}
