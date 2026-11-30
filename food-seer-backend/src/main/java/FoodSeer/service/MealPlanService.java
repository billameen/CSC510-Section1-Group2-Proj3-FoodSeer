package FoodSeer.service;

import java.time.LocalDate;

import FoodSeer.dto.MealPlanDto;
import FoodSeer.dto.MealPlanRequestDto;

/**
 * Weekly meal plans for the signed-in customer (Milestone 7). Every method
 * works only on that customer's own plans: another customer's plan id is
 * reported as not found.
 */
public interface MealPlanService {

    /**
     * Plans a week, or replans it. Meals that are locked, ordered or eaten are
     * kept; every other meal is planned again.
     *
     * @param request
     *            the week and rules; missing fields keep the current setting
     * @return the plan
     */
    MealPlanDto generate(MealPlanRequestDto request);

    /**
     * @param weekStart
     *            any day of the week; this week if null
     * @return the customer's plan for that week
     * @throws FoodSeer.exception.ResourceNotFoundException
     *             if there is none yet
     */
    MealPlanDto current(LocalDate weekStart);

    /**
     * Picks different dishes for one meal and leaves the rest of the week alone.
     *
     * @param planId
     *            the plan
     * @param date
     *            the meal's day
     * @param mealType
     *            BREAKFAST, LUNCH or DINNER
     * @return the plan
     */
    MealPlanDto swap(Long planId, LocalDate date, String mealType);

    /**
     * Pins or unpins one meal.
     *
     * @param planId
     *            the plan
     * @param date
     *            the meal's day
     * @param mealType
     *            the meal
     * @param locked
     *            true to pin
     * @return the plan
     */
    MealPlanDto lock(Long planId, LocalDate date, String mealType, boolean locked);

    /**
     * Makes two meals trade places, if every rule still holds.
     *
     * @param planId
     *            the plan
     * @param date
     *            one meal's day
     * @param mealType
     *            one meal
     * @param toDate
     *            the other meal's day
     * @param toMealType
     *            the other meal
     * @return the plan
     */
    MealPlanDto move(Long planId, LocalDate date, String mealType, LocalDate toDate, String toMealType);

    /**
     * Orders one meal through the normal order path.
     *
     * @param planId
     *            the plan
     * @param date
     *            the meal's day
     * @param mealType
     *            the meal
     * @return the plan, with the meal's order id
     */
    MealPlanDto orderMeal(Long planId, LocalDate date, String mealType);

    /**
     * Orders every meal of one day that is not ordered yet, as one order.
     *
     * @param planId
     *            the plan
     * @param date
     *            the day
     * @return the plan
     */
    MealPlanDto orderDay(Long planId, LocalDate date);

    /**
     * Marks one of today's meals as eaten, logging its calories for Personal
     * Diet unless it was ordered (an order's calories already count).
     *
     * @param planId
     *            the plan
     * @param date
     *            today
     * @param mealType
     *            the meal
     * @return the plan
     */
    MealPlanDto markEaten(Long planId, LocalDate date, String mealType);
}
