package FoodSeer.frontend;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.Alert;
import org.openqa.selenium.By;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.Select;
import org.openqa.selenium.support.ui.WebDriverWait;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;

import FoodSeer.dto.NewOrderRequest;
import FoodSeer.entity.DriverStats;
import FoodSeer.entity.Food;
import FoodSeer.entity.User;
import FoodSeer.repositories.DriverStatsRepository;
import FoodSeer.repositories.FoodRepository;
import FoodSeer.repositories.OrderEventRepository;
import FoodSeer.repositories.OrderRepository;
import FoodSeer.repositories.OutboxEventRepository;
import FoodSeer.repositories.UserRepository;
import FoodSeer.service.OrderService;
import io.github.bonigarcia.wdm.WebDriverManager;

/**
 * Rating dishes on the customer's My Orders page, against the real app:
 * this test's backend on :8080 and the React app on :3000. It replaces an
 * older test that clicked through a hand-written HTML copy of the page.
 */
@Tag ( "e2e" )
@SpringBootTest ( webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT )
// Not used here, but it keeps this class's Spring context identical to the
// other e2e tests'. A different context would start a second server on 8080
// while the cached one still holds it ("Port 8080 is already in use").
@AutoConfigureMockMvc
class OrdersTest {

    private static final String   BASE_URL  = "http://localhost:3000/";
    private static final String   CUSTOMER  = "ratingcustomerui";
    private static final String   DRIVER    = "ratingdriverui";
    private static final String   DELIVERED = "Rating UI delivered order";
    private static final String   PLACED    = "Rating UI placed order";

    @Autowired
    private UserRepository        userRepository;
    @Autowired
    private DriverStatsRepository driverStatsRepository;
    @Autowired
    private FoodRepository        foodRepository;
    @Autowired
    private OrderRepository       orderRepository;
    @Autowired
    private OrderEventRepository  events;
    @Autowired
    private OutboxEventRepository outbox;
    @Autowired
    private OrderService          orderService;
    @Autowired
    private PasswordEncoder       passwordEncoder;

    private final List<Food>      foods     = new ArrayList<>();
    private ChromeDriver          browser;
    private Food                  deliveredDish;

    @BeforeEach
    void setUp () {
        if ( System.getProperty( "webdriver.chrome.driver" ) == null ) {
            WebDriverManager.chromedriver().setup();
        }
        cleanUp();
        userRepository.save( User.builder().username( CUSTOMER ).email( CUSTOMER + "@test.com" )
                .password( passwordEncoder.encode( "password123" ) ).role( "ROLE_CUSTOMER" )
                .costPreference( "MODERATE" ).dietaryRestrictions( "" ).build() );
        userRepository.save( User.builder().username( DRIVER ).email( DRIVER + "@test.com" )
                .password( passwordEncoder.encode( "password123" ) ).role( "ROLE_DRIVER" ).build() );
        final DriverStats stats = new DriverStats();
        stats.setUsername( DRIVER );
        driverStatsRepository.save( stats );

        deliveredDish = save( new Food( "RATING UI CURRY", 10, 12, new ArrayList<>() ) );
        final Food waitingDish = save( new Food( "RATING UI SALAD", 10, 9, new ArrayList<>() ) );

        final Long deliveredId = placeOrder( DELIVERED, deliveredDish );
        placeOrder( PLACED, waitingDish );

        // The driver takes the first order all the way to Delivered, through
        // the same state machine the driver dashboard uses.
        actAs( DRIVER, "ROLE_DRIVER" );
        orderService.claimOrder( deliveredId );
        orderService.updateOrder( deliveredId, DRIVER, "PICKED_UP" );
        orderService.updateOrder( deliveredId, DRIVER, "DELIVERED" );
        SecurityContextHolder.clearContext();

        final ChromeOptions options = new ChromeOptions();
        options.addArguments( "--no-sandbox", "--disable-dev-shm-usage", "--headless=new", "--window-size=1400,1000" );
        browser = new ChromeDriver( options );
    }

    @AfterEach
    void tearDown () {
        if ( browser != null ) {
            browser.quit();
        }
        SecurityContextHolder.clearContext();
        cleanUp();
    }

    private Food save ( final Food food ) {
        final Food saved = foodRepository.save( food );
        foods.add( saved );
        return saved;
    }

    private Long placeOrder ( final String name, final Food food ) {
        actAs( CUSTOMER, "ROLE_CUSTOMER" );
        final Long id = orderService.createOrder( NewOrderRequest.of( name, List.of( food.getId() ) ) ).getId();
        SecurityContextHolder.clearContext();
        return id;
    }

    private static void actAs ( final String username, final String role ) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken( username, null, List.of( new SimpleGrantedAuthority( role ) ) ) );
    }

    private void cleanUp () {
        userRepository.findByUsername( CUSTOMER ).ifPresent( customer -> {
            orderRepository.findByUser( customer ).forEach( order -> {
                outbox.deleteAll( outbox.findByOrderIdOrderByIdAsc( order.getId() ) );
                events.deleteAll( events.findByOrderIdOrderByIdAsc( order.getId() ) );
                orderRepository.delete( order );
            } );
            userRepository.delete( customer );
        } );
        driverStatsRepository.findByUsername( DRIVER ).ifPresent( driverStatsRepository::delete );
        userRepository.findByUsername( DRIVER ).ifPresent( userRepository::delete );
        foods.forEach( food -> foodRepository.deleteById( food.getId() ) );
        foods.clear();
    }

    private WebDriverWait waitFor () {
        return new WebDriverWait( browser, Duration.ofSeconds( 10 ) );
    }

    private void openMyOrders () {
        browser.get( BASE_URL );
        waitFor().until( ExpectedConditions.visibilityOfElementLocated( By.id( "username" ) ) ).sendKeys( CUSTOMER );
        browser.findElement( By.id( "password" ) ).sendKeys( "password123" );
        browser.findElement( By.cssSelector( "button[type='submit']" ) ).click();
        waitFor().until( ExpectedConditions.urlContains( "preferences" ) );
        browser.get( BASE_URL + "orders" );
    }

    /** The order card whose heading is exactly this order's name. */
    private static By card ( final String orderName ) {
        return By.xpath( "//div[contains(@class,'order-card')][.//h3[normalize-space(.)='" + orderName + "']]" );
    }

    /** Waits for the order's card and scrolls it into view, so its controls can be used. */
    private WebElement waitForCard ( final String orderName ) {
        final WebElement found = waitFor().until( ExpectedConditions.presenceOfElementLocated( card( orderName ) ) );
        ( (JavascriptExecutor) browser ).executeScript( "arguments[0].scrollIntoView({block: 'center'});", found );
        return found;
    }

    private static String text ( final WebElement element ) {
        final String text = element.getAttribute( "textContent" );
        return text == null ? "" : text;
    }

    @Test
    void aDeliveredDishIsRatedOnceAndTheRatingIsSaved () {
        openMyOrders();
        final WebElement order = waitForCard( DELIVERED );

        final Select rating = new Select( order.findElement( By.tagName( "select" ) ) );
        assertEquals( "5", rating.getFirstSelectedOption().getAttribute( "value" ), "ratings start at 5 stars" );
        rating.selectByValue( "3.5" );
        order.findElement( By.xpath( ".//button[normalize-space(.)='Rate']" ) ).click();

        final Alert alert = waitFor().until( ExpectedConditions.alertIsPresent() );
        assertTrue( alert.getText().contains( "Rating submitted" ), alert.getText() );
        alert.accept();

        waitFor().until( d -> text( d.findElement( card( DELIVERED ) ) ).contains( "Rated" ) );
        final Food saved = foodRepository.findById( deliveredDish.getId() ).orElseThrow();
        assertEquals( 3.5, saved.getRating(), 0.0001 );
        assertEquals( 1, saved.getNumberOfRatings().intValue() );

        // After a reload the dish still shows as rated, with nothing left to submit.
        browser.navigate().refresh();
        final WebElement reloaded = waitForCard( DELIVERED );
        waitFor().until( d -> text( d.findElement( card( DELIVERED ) ) ).contains( "Rated" ) );
        assertTrue( reloaded.findElements( By.xpath( ".//button[normalize-space(.)='Rate']" ) ).isEmpty(),
                "a rated dish has no Rate button" );
    }

    @Test
    void anOrderThatIsNotDeliveredCannotBeRated () {
        openMyOrders();
        final WebElement order = waitForCard( PLACED );

        waitFor().until( d -> text( d.findElement( card( PLACED ) ) ).contains( "Wait for delivery" ) );
        assertTrue( order.findElements( By.tagName( "select" ) ).isEmpty(), "no rating picker before delivery" );
        assertTrue( order.findElements( By.xpath( ".//button[normalize-space(.)='Rate']" ) ).isEmpty(),
                "no Rate button before delivery" );
    }
}
