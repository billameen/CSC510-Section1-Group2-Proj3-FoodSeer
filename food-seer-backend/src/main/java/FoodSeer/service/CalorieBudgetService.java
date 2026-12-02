package FoodSeer.service;

// returned by getConsumptionHistory, one row per day
import java.util.List;

import FoodSeer.dto.CalorieBudgetDto;
// the per-day row type returned by getConsumptionHistory below
import FoodSeer.dto.DailyCalorieHistoryDto;
import FoodSeer.dto.FoodRecommendationDto;
import FoodSeer.entity.User;

/**
 * Computes a customer's remaining calorie budget for today and uses it
 * to recommend menu items, per the Fitness-Based Calorie Tracking use case.
 */
// contract for budget computation, food recommendation, and meal logging; implemented by CalorieBudgetServiceImpl
public interface CalorieBudgetService {

    /**
     * Computes the calorie budget for the given user.
     */
    // returns burned/goal/consumed/remaining for the given user, for today
    CalorieBudgetDto getBudgetFor(User user);

    /**
     * Returns menu items that are safe for the given user's saved allergies
     * and fit within their remaining calorie budget. Falls back to every
     * safe item, with budgetApplied=false, if the budget cannot be computed
     * (no fitness data, or no goal set). Unsafe items are never returned.
     */
    // returns the allergy-safe, budget-filtered (or, if not computable, every safe) menu for the given user
    FoodRecommendationDto getRecommendedFoodsFor(User user);

    /**
     * Logs (or updates) the calories consumed for one meal slot today.
     *
     * @param user the user logging the meal
     * @param mealType one of FoodSeer.constant.MealType's values
     * @param calories calories consumed for this meal
     * @return the updated budget, reflecting the new total
     * @throws IllegalArgumentException if mealType is not a recognized value or calories is negative
     */
    // upserts today's entry for one meal slot and returns the recomputed budget
    CalorieBudgetDto logMeal(User user, String mealType, int calories);

    /**
     * Returns the user's total calories consumed (orders + logged meals)
     * for every day they have history for, most recent day first.
     */
    // powers the calorie-history page: one row per calendar day the user has any consumption recorded
    List<DailyCalorieHistoryDto> getConsumptionHistory(User user);
}
