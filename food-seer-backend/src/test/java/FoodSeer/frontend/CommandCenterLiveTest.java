package FoodSeer.frontend;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.By;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;

import FoodSeer.constant.OrderStatus;
import FoodSeer.entity.DriverStats;
import FoodSeer.entity.Food;
import FoodSeer.entity.Order;
import FoodSeer.entity.User;
import FoodSeer.live.OutboxDispatcher;
import FoodSeer.ops.OpsProperties;
import FoodSeer.repositories.DriverStatsRepository;
import FoodSeer.repositories.FoodRepository;
import FoodSeer.repositories.OrderEventRepository;
import FoodSeer.repositories.OrderRepository;
import FoodSeer.repositories.OutboxEventRepository;
import FoodSeer.repositories.UserRepository;
import io.github.bonigarcia.wdm.WebDriverManager;

/**
 * Milestone 8 acceptance test with three real browsers: a customer places an
 * order through the Create Order page, and it appears on the staff member's
 * Command Center within 1 s with no refresh; the driver's claim then moves it
 * to the Claimed column. Needs the frontend on :3000, like the other Selenium
 * tests.
 *
 * Same Spring configuration as the other Selenium tests, so they share one
 * server on port 8080. Scheduling is off in tests, so this test runs the
 * outbox dispatcher itself, every 200 ms like the real schedule.
 */
@Tag ( "e2e" )
@SpringBootTest ( webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT )
@AutoConfigureMockMvc
class CommandCenterLiveTest {

    private static final String BASE_URL = "http://localhost:3000/";
    private static final String CUSTOMER = "cccustomerui";
    private static final String DRIVER   = "ccdriverui";
    private static final String STAFF    = "ccstaffui";
    private static final String DISH     = "CC LIVE CURRY";

    /** The acceptance limit: placed in one browser, on the board in another. */
    private static final long   LIMIT_MS = 1000;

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
    private PasswordEncoder       passwordEncoder;
    @Autowired
    private OutboxDispatcher      dispatcher;
    @Autowired
    private OpsProperties         ops;

    private ScheduledExecutorService dispatching;

    private final List<ChromeDriver> browsers = new ArrayList<>();
    private Food                     food;

    @BeforeEach
    void setUp () {
        if ( System.getProperty( "webdriver.chrome.driver" ) == null ) {
            WebDriverManager.chromedriver().setup();
        }
        cleanUp();
        // The new ticket is the youngest, and each column shows the oldest
        // first, so it is only visible if fewer than the cap are already open.
        final int open = orderRepository.findByStatusIn( List.of( OrderStatus.PLACED ) ).size();
        assertTrue( open < ops.boardColumnCap(), "The test database already has " + open
                + " Placed orders, so a new ticket would be under \"+N more\". Clear them and rerun." );

        userRepository.save( User.builder().username( CUSTOMER ).email( CUSTOMER + "@test.com" )
                .password( passwordEncoder.encode( "password123" ) ).role( "ROLE_CUSTOMER" )
                .costPreference( "MODERATE" ).dailyCalorieGoal( 2000 ).dietaryRestrictions( "" ).build() );
        userRepository.save( User.builder().username( DRIVER ).email( DRIVER + "@test.com" )
                .password( passwordEncoder.encode( "password123" ) ).role( "ROLE_DRIVER" ).build() );
        userRepository.save( User.builder().username( STAFF ).email( STAFF + "@test.com" )
                .password( passwordEncoder.encode( "password123" ) ).role( "ROLE_STAFF" ).build() );
        final DriverStats stats = new DriverStats();
        stats.setUsername( DRIVER );
        driverStatsRepository.save( stats );
        food = foodRepository.save( new Food( DISH, 50, 9, new ArrayList<>() ) );

        dispatching = Executors.newSingleThreadScheduledExecutor();
        dispatching.scheduleWithFixedDelay( () -> {
            try {
                dispatcher.dispatch();
            }
            catch ( final RuntimeException e ) {
                // Retried on the next tick, like the real schedule.
            }
        }, 0, 200, TimeUnit.MILLISECONDS );
    }

    @AfterEach
    void tearDown () {
        if ( dispatching != null ) {
            dispatching.shutdownNow();
        }
        browsers.forEach( ChromeDriver::quit );
        cleanUp();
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
        userRepository.findByUsername( STAFF ).ifPresent( userRepository::delete );
        foodRepository.findAll().stream().filter( f -> DISH.equals( f.getFoodName() ) )
                .forEach( foodRepository::delete );
    }

    private ChromeDriver browser () {
        final ChromeOptions options = new ChromeOptions();
        options.addArguments( "--no-sandbox", "--disable-dev-shm-usage", "--headless", "--window-size=1920,1080" );
        final ChromeDriver browser = new ChromeDriver( options );
        browsers.add( browser );
        return browser;
    }

    private static WebDriverWait waitFor ( final ChromeDriver browser ) {
        return new WebDriverWait( browser, Duration.ofSeconds( 10 ) );
    }

    private static void logIn ( final ChromeDriver browser, final String username, final String urlPart ) {
        browser.get( BASE_URL );
        waitFor( browser ).until( ExpectedConditions.visibilityOfElementLocated( By.id( "username" ) ) )
                .sendKeys( username );
        browser.findElement( By.id( "password" ) ).sendKeys( "password123" );
        browser.findElement( By.cssSelector( "button[type='submit']" ) ).click();
        waitFor( browser ).until( ExpectedConditions.urlContains( urlPart ) );
    }

    private static String text ( final WebElement element ) {
        final String text = element.getAttribute( "textContent" );
        return text == null ? "" : text;
    }

    private static void jsClick ( final ChromeDriver browser, final WebElement element ) {
        ( (JavascriptExecutor) browser ).executeScript( "arguments[0].scrollIntoView(); arguments[0].click();",
                element );
    }

    /** This test's ticket in a column, found by its unique dish, or null. */
    private static WebElement ticketIn ( final ChromeDriver staff, final String column ) {
        return staff.findElements( By.cssSelector( "[data-testid='column-" + column + "'] .cc-ticket" ) ).stream()
                .filter( t -> text( t ).contains( DISH ) ).findFirst().orElse( null );
    }

    @Test
    void aCustomersOrderAppearsWithinOneSecondAndTheDriversClaimMovesIt () {
        // Staff: the Command Center, live.
        final ChromeDriver staff = browser();
        logIn( staff, STAFF, "order-management" );
        staff.get( BASE_URL + "command-center" );
        waitFor( staff ).until(
                ExpectedConditions.textToBePresentInElementLocated( By.cssSelector( ".live-status" ), "Live" ) );
        ( (JavascriptExecutor) staff ).executeScript( "window.__stillTheSamePage = true;" );
        assertEquals( null, ticketIn( staff, "Placed" ) );

        // Customer: fill the cart on Create Order.
        final ChromeDriver customer = browser();
        logIn( customer, CUSTOMER, "preferences" );
        customer.get( BASE_URL + "create-order" );
        final WebElement dish = waitFor( customer ).until( ExpectedConditions.presenceOfElementLocated( By.xpath(
                "//div[contains(@class,'food-item')][.//h3[normalize-space(.)='" + DISH + "']]//button[contains(@class,'add-button')]" ) ) );
        jsClick( customer, dish );
        customer.findElement( By.id( "orderName" ) ).sendKeys( "Command Center order" );
        final WebElement place = waitFor( customer ).until(
                ExpectedConditions.elementToBeClickable( By.cssSelector( ".submit-button" ) ) );

        // Place it, and time how long until the staff board shows it.
        final long start = System.nanoTime();
        jsClick( customer, place );
        new WebDriverWait( staff, Duration.ofMillis( LIMIT_MS ), Duration.ofMillis( 20 ) )
                .until( d -> ticketIn( staff, "Placed" ) != null );
        final long elapsedMs = ( System.nanoTime() - start ) / 1_000_000;
        System.out.println( "Command Center: order on the board " + elapsedMs + " ms after Place Order" );
        assertTrue( elapsedMs <= LIMIT_MS, "took " + elapsedMs + " ms" );

        // The customer's page confirms with an alert; close it.
        waitFor( customer ).until( ExpectedConditions.alertIsPresent() ).accept();

        final User me = userRepository.findByUsername( CUSTOMER ).orElseThrow();
        final List<Order> placed = orderRepository.findByUser( me );
        assertEquals( 1, placed.size() );
        final Long orderId = placed.get( 0 ).getId();
        assertEquals( "ticket-" + orderId, ticketIn( staff, "Placed" ).getAttribute( "data-testid" ) );

        // Driver: claim it from the dashboard.
        final ChromeDriver driver = browser();
        logIn( driver, DRIVER, "driver" );
        final WebElement claim = waitFor( driver ).until( ExpectedConditions.presenceOfElementLocated( By.xpath(
                "//div[contains(@class,'order-card')][.//h3[normalize-space(.)='Order #" + orderId
                        + "']]//button[contains(.,'Claim Order')]" ) ) );
        jsClick( driver, claim );

        // The ticket moves to Claimed with the driver's name.
        waitFor( staff ).until( d -> {
            final WebElement t = ticketIn( staff, "Claimed" );
            return t != null && text( t ).contains( DRIVER );
        } );
        assertEquals( null, ticketIn( staff, "Placed" ) );

        assertEquals( Boolean.TRUE,
                ( (JavascriptExecutor) staff ).executeScript( "return window.__stillTheSamePage === true;" ),
                "the Command Center was never reloaded" );
    }
}
