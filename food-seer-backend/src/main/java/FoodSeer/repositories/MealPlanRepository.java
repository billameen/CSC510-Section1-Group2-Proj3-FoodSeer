package FoodSeer.repositories;

import java.time.LocalDate;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import FoodSeer.entity.MealPlan;
import FoodSeer.entity.User;

/**
 * Weekly meal plans. Every lookup is by owner, so one customer can never load
 * another's plan.
 */
public interface MealPlanRepository extends JpaRepository<MealPlan, Long> {

    /**
     * @param user
     *            the customer
     * @param weekStart
     *            the plan's first day
     * @return that customer's plan for that week, if any
     */
    Optional<MealPlan> findByUserAndWeekStart ( User user, LocalDate weekStart );

    /**
     * @param id
     *            a plan id
     * @param user
     *            the customer
     * @return the plan if it exists and belongs to that customer
     */
    Optional<MealPlan> findByIdAndUser ( Long id, User user );
}
