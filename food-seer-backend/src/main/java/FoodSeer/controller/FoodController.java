package FoodSeer.controller;

import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.parameters.P;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam; // Added this import
import org.springframework.web.bind.annotation.RestController;

import FoodSeer.dto.FoodDto;
// response shape for the new withinCalorieBudget endpoint below
import FoodSeer.dto.FoodRecommendationDto;
import FoodSeer.dto.SafeMenuDto;
import FoodSeer.dto.SafetyCheckDto;
// supplies the budget-aware recommendation logic
import FoodSeer.service.CalorieBudgetService;
import FoodSeer.service.FoodService;
import FoodSeer.service.SafeMenuService;
// used to resolve the currently authenticated user for the new endpoint below
import FoodSeer.service.UserService;

/**
 * Controller class for food
 */
@CrossOrigin ( "*" )
@RestController
@RequestMapping ( "/api/foods" )
public class FoodController {

    /**
     * Food service to use
     */
    @Autowired
    private FoodService foodService;

    // computes the calorie-aware recommendation for getFoodsWithinCalorieBudget below
    @Autowired
    private CalorieBudgetService calorieBudgetService;

    // resolves the authenticated caller for getFoodsWithinCalorieBudget below
    @Autowired
    private UserService userService;

    /** Filters the menu for the calling customer (GET /api/foods/safe). */
    @Autowired
    private SafeMenuService safeMenuService;

    /**
     * Gets the food based on the ID parameter
     *
     * @param id
     * The ID of the food to return
     * @return The food
     */
    @PreAuthorize("hasAnyRole('CUSTOMER', 'DRIVER', 'STAFF', 'ADMIN')")
    @GetMapping ( "{id}" )
    public ResponseEntity<FoodDto> getFood ( @PathVariable ( "id" ) final Long id ) {
        final FoodDto foodDto = foodService.getFoodById( id );
        return ResponseEntity.ok( foodDto );
    }

    /**
     * POST mapping to create a food
     *
     * @param foodDto
     * The food DTO to create
     * @return response from creation
     */
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    @PostMapping
    public ResponseEntity<FoodDto> createFood ( @RequestBody final FoodDto foodDto ) {
        if ( foodService.isDuplicateName( foodDto.getFoodName() ) ) {
            return new ResponseEntity<>( foodDto, HttpStatus.CONFLICT );
        }

        // Validate food before saving
        if ( !foodService.isValidFood( foodDto ) ) {
            return new ResponseEntity<>( foodDto, HttpStatus.BAD_REQUEST );
        }

        final FoodDto savedFoodDto = foodService.createFood( foodDto );
        return ResponseEntity.ok( savedFoodDto );
    }

    /**
     * REST API method to provide GET access to all foods in the system
     *
     * @return JSON representation of all foods
     */
    @PreAuthorize("hasAnyRole('CUSTOMER', 'DRIVER', 'STAFF', 'ADMIN')")
    @GetMapping
    public List<FoodDto> getFoods () {
        return foodService.getAllFoods();
    }

    /**
     * Returns menu items that fit within the current customer's remaining
     * calorie budget for today, per the Fitness-Based Calorie Tracking use
     * case. Falls back to the full menu (with budgetApplied=false) if the
     * budget cannot be computed yet.
     *
     * @return the calorie-aware recommendation
     */
    // new endpoint: GET /api/foods/withinCalorieBudget
    @PreAuthorize("hasRole('CUSTOMER')")
    @GetMapping ( "/withinCalorieBudget" )
    public ResponseEntity<FoodRecommendationDto> getFoodsWithinCalorieBudget () {
        // resolve who's calling, via Spring Security's context
        final var currentUser = userService.getCurrentUser();
        // no authenticated user means this request can't be fulfilled
        if (currentUser == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        // delegate the actual filtering logic to CalorieBudgetService
        return ResponseEntity.ok( calorieBudgetService.getRecommendedFoodsFor( currentUser ) );
    }

    /**
     * Returns the dishes the calling customer may be shown: their saved
     * allergies (matched by AllergenMatcher, so plurals, groups and diets
     * count), their budget tier and stock, all applied on the server with the
     * same rule the AI assistant and the meal planner use. Says how many dishes
     * were hidden for each reason.
     *
     * @return the customer's safe menu
     */
    @PreAuthorize ( "hasRole('CUSTOMER')" )
    @GetMapping ( "/safe" )
    public ResponseEntity<SafeMenuDto> getSafeFoods () {
        final var currentUser = userService.getCurrentUser();
        if ( currentUser == null ) {
            return ResponseEntity.status( HttpStatus.UNAUTHORIZED ).build();
        }
        return ResponseEntity.ok( safeMenuService.getSafeMenuFor( currentUser ) );
    }

    /**
     * Checks items that are not on the menu, such as the pantry pairing
     * recipes, against the calling customer's saved restrictions, with the
     * same rule as the safe menu. The body maps an id the client chooses to
     * that item's allergen tags, e.g. {"2": ["MILK", "DAIRY"]}.
     *
     * @param tagsByKey
     *            each item's allergen tags, by id (at most 100 items)
     * @return the ids of the items the customer must not be offered
     */
    @PreAuthorize ( "hasRole('CUSTOMER')" )
    @PostMapping ( "/safe/check" )
    public ResponseEntity<SafetyCheckDto> checkSafety ( @RequestBody final Map<String, List<String>> tagsByKey ) {
        final var currentUser = userService.getCurrentUser();
        if ( currentUser == null ) {
            return ResponseEntity.status( HttpStatus.UNAUTHORIZED ).build();
        }
        return ResponseEntity.ok( safeMenuService.checkTags( currentUser, tagsByKey ) );
    }

    /**
     * Deletes the food based on params
     *
     * @param foodId
     * Id of the food to delete
     * @return Response Entity
     */
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    @DeleteMapping ( "{id}" )
    public ResponseEntity<String> deleteFood ( @PathVariable ( "id" ) final Long foodId ) {
        try {
            foodService.deleteFood( foodId );
            return ResponseEntity.ok( "Food deleted successfully." );
        } catch (final IllegalStateException e) {
            // Food is part of unfulfilled orders
            return ResponseEntity.status(HttpStatus.CONFLICT).body(e.getMessage());
        }
    }

    /**
     * Updates an existing food's details (amount, price, and allergies).
     *
     * @param foodDto
     * FoodDto containing the updated fields
     * @return ResponseEntity containing the updated FoodDto
     */
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    @PostMapping ( "/updateFood" )
    public ResponseEntity<FoodDto> updateFood ( @RequestBody final FoodDto foodDto ) {
        // Check if food exists first by ID or name
        final String name = foodDto.getFoodName();
        if (name == null || name.trim().isEmpty()) {
            return new ResponseEntity<>(HttpStatus.BAD_REQUEST);
        }

        // Verify that food exists
        if (!foodService.isDuplicateName(name)) {
            return new ResponseEntity<>(HttpStatus.NOT_FOUND);
        }

        // Validate updated values
        if (foodDto.getAmount() < 0 || foodDto.getPrice() < 0) {
            return new ResponseEntity<>(HttpStatus.BAD_REQUEST);
        }

        // Perform the update using new service signature
        final FoodDto updatedFood = foodService.updateFood(
            name,
            foodDto.getAmount(),
            foodDto.getPrice(),
            foodDto.getAllergies(),
            // pass the incoming calories value through to the service layer
            foodDto.getCalories()
        );

        // Meal-type tags are optional in the request: absent means keep the current ones.
        if (foodDto.getMealTypes() != null) {
            return ResponseEntity.ok(foodService.setMealTypes(name, foodDto.getMealTypes()));
        }
        return ResponseEntity.ok(updatedFood);
    }

    /**
     * Rates a food item within a specific order context. Only the customer
     * who placed the order may rate it, once the driver has delivered it, and
     * each dish once per order.
     * Endpoint: POST /api/foods/orders/{orderId}/{foodId}/rate?rating=5.0
     *
     * @param orderId The ID of the order
     * @param foodId The ID of the food
     * @param rating The rating value (0-5)
     * @return The updated FoodDto with new average; 400 for a bad rating or a
     *         dish not in the order, 409 if not delivered or already rated
     */
    @PreAuthorize("hasRole('CUSTOMER') and @orderAccess.isOwner(authentication, #orderId)")
    @PostMapping("/orders/{orderId}/{foodId}/rate")
    public ResponseEntity<FoodDto> rateFood(
            @P("orderId") @PathVariable final Long orderId,
            @PathVariable final Long foodId,
            @RequestParam final Double rating) {
        // Errors map through GlobalExceptionHandler: IllegalState -> 409,
        // IllegalArgument -> 400, not found -> 404.
        return ResponseEntity.ok(foodService.rateFoodInOrder(orderId, foodId, rating));
    }

}
