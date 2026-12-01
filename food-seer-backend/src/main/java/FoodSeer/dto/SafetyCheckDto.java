package FoodSeer.dto;

import java.util.List;

/**
 * Response of {@code POST /api/foods/safe/check}: the keys of the items whose
 * allergen tags touch the caller's saved restrictions, in sorted order.
 *
 * @param unsafe
 *            the keys the client sent for the items it must not suggest
 */
public record SafetyCheckDto(List<String> unsafe) {
}
