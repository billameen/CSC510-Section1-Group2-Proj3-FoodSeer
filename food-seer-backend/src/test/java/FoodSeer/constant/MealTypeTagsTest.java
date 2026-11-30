package FoodSeer.constant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

import FoodSeer.dto.FoodDto;
import FoodSeer.entity.Food;
import FoodSeer.mapper.FoodMapper;

class MealTypeTagsTest {

    @Test
    void normalizeAllUppercasesDedupesAndOrdersByMeal() {
        assertEquals(List.of("BREAKFAST", "DINNER"), MealType.normalizeAll(List.of("dinner", " Breakfast ", "DINNER")));
        assertEquals(List.of(), MealType.normalizeAll(null));
        assertEquals(List.of(), MealType.normalizeAll(List.of()));
    }

    @Test
    void normalizeAllRejectsAnythingButTheThreeMeals() {
        assertThrows(IllegalArgumentException.class, () -> MealType.normalizeAll(List.of("BRUNCH")));
        assertThrows(IllegalArgumentException.class, () -> MealType.normalizeAll(Arrays.asList("LUNCH", null)));
        assertThrows(IllegalArgumentException.class, () -> MealType.normalizeAll(List.of("")));
    }

    @Test
    void theMapperCarriesTagsBothWays() {
        final Food food = new Food("BAGEL", 5, 4, List.of("WHEAT"));
        food.setMealTypes(List.of("BREAKFAST"));

        final FoodDto dto = FoodMapper.mapToFoodDto(food);
        assertEquals(List.of("BREAKFAST"), dto.getMealTypes());

        dto.setMealTypes(List.of("dinner", "lunch"));
        assertEquals(List.of("LUNCH", "DINNER"), FoodMapper.mapToFood(dto).getMealTypes());
    }

    @Test
    void aDtoWithoutTagsMapsToAnyMeal() {
        final FoodDto dto = new FoodDto("SOUP", 5, 6, List.of());

        assertEquals(List.of(), FoodMapper.mapToFood(dto).getMealTypes());
    }

    @Test
    void theMapperRejectsUnknownMealTypes() {
        final FoodDto dto = new FoodDto("SOUP", 5, 6, List.of());
        dto.setMealTypes(List.of("SNACK"));

        assertThrows(IllegalArgumentException.class, () -> FoodMapper.mapToFood(dto));
    }

    /** V5 tags existing databases by name; it must tag exactly what DataInitializer tags a fresh one with. */
    @Test
    void theMigrationTagsTheSameDishesAsTheSeed() throws IOException {
        final String sql;
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("db/migration/V5__food_meal_types.sql")) {
            assertTrue(in != null, "V5__food_meal_types.sql is not on the classpath");
            sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        final Map<String, Set<String>> fromSql = new TreeMap<>();
        final Matcher insert = Pattern.compile("select id, '(\\w+)' from foods\\s+where food_name in \\(([^)]*)\\)")
                .matcher(sql);
        while (insert.find()) {
            final Matcher name = Pattern.compile("'([^']+)'").matcher(insert.group(2));
            while (name.find()) {
                fromSql.computeIfAbsent(name.group(1), n -> new TreeSet<>()).add(insert.group(1));
            }
        }
        final Map<String, Set<String>> fromSeed = new TreeMap<>();
        SeedMealTypes.TAGS.forEach((dish, meals) -> fromSeed.put(dish, new TreeSet<>(meals)));

        assertEquals(fromSeed, fromSql);
    }
}
