package FoodSeer.repositories;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase.Replace;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;

import FoodSeer.entity.Food;
import FoodSeer.entity.MealPlan;
import FoodSeer.entity.MealPlanEntry;
import FoodSeer.entity.User;
import jakarta.persistence.EntityManager;

/**
 * Runs against the real database with the Flyway schema, so it also checks
 * that V6__meal_plans.sql matches MealPlan and MealPlanEntry. Each test rolls
 * back, so no plan is left to block deleting users in other tests.
 */
@DataJpaTest
@AutoConfigureTestDatabase ( replace = Replace.NONE )
class MealPlanRepositoryTest {

    private static final LocalDate MONDAY = LocalDate.of( 2026, 11, 30 );

    @Autowired
    private MealPlanRepository plans;

    @Autowired
    private UserRepository users;

    @Autowired
    private EntityManager entityManager;

    private User customer ( final String name ) {
        return users.save( User.builder().username( name ).email( name + "@plan.test" ).password( "x" )
                .role( "ROLE_CUSTOMER" ).build() );
    }

    private static MealPlan plan ( final User owner, final LocalDate weekStart ) {
        final MealPlan plan = new MealPlan();
        plan.setUser( owner );
        plan.setWeekStart( weekStart );
        plan.setDailyCalorieTarget( 2000 );
        plan.setWeeklyPriceCap( 300 );
        plan.setMaxRepeats( 2 );
        plan.setSkipMeals( "BREAKFAST" );
        plan.setSeed( 42L );
        plan.setCreatedAt( LocalDateTime.of( 2026, 11, 29, 12, 0 ) );
        plan.setSummary( "A steady week." );
        return plan;
    }

    private static Food food ( final long id, final String name, final int calories, final int price ) {
        final Food food = new Food( name, 5, price, List.of() );
        food.setId( id );
        food.setCalories( calories );
        return food;
    }

    @Test
    void savesAPlanWithItsDishesAndReadsThemBackInOrder () {
        final User sam = customer( "plan_sam" );
        final MealPlan plan = plan( sam, MONDAY );
        final MealPlanEntry dinnerMain = new MealPlanEntry( MONDAY, "DINNER", 0, food( 19, "STEAK", 679, 28 ) );
        dinnerMain.setLocked( true );
        dinnerMain.setOrderId( 77L );
        plan.addEntry( new MealPlanEntry( MONDAY.plusDays( 1 ), "LUNCH", 0, food( 12, "PASTA", 600, 14 ) ) );
        plan.addEntry( dinnerMain );
        plan.addEntry( new MealPlanEntry( MONDAY, "DINNER", 1, food( 10, "GARDEN SALAD", 120, 10 ) ) );
        plans.saveAndFlush( plan );
        entityManager.clear();

        final MealPlan loaded = plans.findByUserAndWeekStart( sam, MONDAY ).orElseThrow();

        assertEquals( 2000, loaded.getDailyCalorieTarget() );
        assertEquals( 300, loaded.getWeeklyPriceCap() );
        assertEquals( "BREAKFAST", loaded.getSkipMeals() );
        assertEquals( List.of( "STEAK", "GARDEN SALAD", "PASTA" ),
                loaded.getEntries().stream().map( MealPlanEntry::getFoodName ).toList() );
        final MealPlanEntry first = loaded.getEntries().get( 0 );
        assertTrue( first.isLocked() );
        assertEquals( 77L, first.getOrderId() );
        assertEquals( 679, first.getCalories() );
        assertFalse( first.isEaten() );
    }

    @Test
    void removingAnEntryFromThePlanDeletesIt () {
        final MealPlan plan = plan( customer( "plan_ana" ), MONDAY );
        plan.addEntry( new MealPlanEntry( MONDAY, "LUNCH", 0, food( 12, "PASTA", 600, 14 ) ) );
        plan.addEntry( new MealPlanEntry( MONDAY, "LUNCH", 1, food( 2, "TEA", 2, 2 ) ) );
        final Long id = plans.saveAndFlush( plan ).getId();
        entityManager.clear();

        final MealPlan loaded = plans.findById( id ).orElseThrow();
        loaded.getEntries().remove( 1 );
        plans.saveAndFlush( loaded );
        entityManager.clear();

        assertEquals( 1, plans.findById( id ).orElseThrow().getEntries().size() );
    }

    @Test
    void anotherCustomerCannotLoadThePlan () {
        final User owner = customer( "plan_owner" );
        final User other = customer( "plan_other" );
        final Long id = plans.saveAndFlush( plan( owner, MONDAY ) ).getId();

        assertTrue( plans.findByIdAndUser( id, owner ).isPresent() );
        assertTrue( plans.findByIdAndUser( id, other ).isEmpty() );
        assertTrue( plans.findByUserAndWeekStart( other, MONDAY ).isEmpty() );
    }

    @Test
    void aCustomerHasOnePlanPerWeek () {
        final User sam = customer( "plan_once" );
        plans.saveAndFlush( plan( sam, MONDAY ) );
        plans.saveAndFlush( plan( sam, MONDAY.plusDays( 7 ) ) );

        assertThrows( DataIntegrityViolationException.class, () -> plans.saveAndFlush( plan( sam, MONDAY ) ) );
    }
}
