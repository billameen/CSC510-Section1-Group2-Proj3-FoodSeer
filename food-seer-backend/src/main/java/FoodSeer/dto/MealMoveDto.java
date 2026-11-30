package FoodSeer.dto;

import java.time.LocalDate;

/**
 * Where to move a meal to; the two meals trade places.
 *
 * @param toDate
 *            the other meal's day
 * @param toMealType
 *            the other meal's type
 */
public record MealMoveDto(LocalDate toDate, String toMealType) {
}
