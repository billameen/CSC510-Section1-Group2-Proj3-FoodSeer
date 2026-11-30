package FoodSeer.planner;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import FoodSeer.entity.Food;

/** The 31-dish menu DataInitializer seeds, with its real prices, calories and meal-type tags. */
public final class SeedMenu {

    /** name, stock, price, calories, then allergen tags. */
    static final Object[][] ROWS = { { "COFFEE", 50, 3, 5, "CAFFEINE" }, { "TEA", 40, 2, 2, "CAFFEINE" },
        { "BAGEL", 30, 4, 250, "GLUTEN", "WHEAT", "SESAME" }, { "BANANA", 60, 1, 105 }, { "APPLE", 50, 2, 95 },
        { "ORANGE JUICE", 25, 5, 110 }, { "YOGURT", 35, 4, 150, "MILK", "DAIRY", "LACTOSE" },
        { "GRANOLA BAR", 45, 3, 190, "TREE-NUTS", "PEANUTS", "GLUTEN", "WHEAT", "SOY" },
        { "TURKEY SANDWICH", 20, 12, 450, "GLUTEN", "WHEAT", "MEAT", "POULTRY", "DAIRY", "EGGS", "MUSTARD" },
        { "GARDEN SALAD", 15, 10, 120 }, { "CAESAR SALAD", 15, 11, 470, "MILK", "DAIRY", "EGGS", "FISH", "GLUTEN",
            "WHEAT" },
        { "PASTA", 18, 14, 600, "GLUTEN", "WHEAT", "EGGS" },
        { "PIZZA SLICE", 25, 8, 285, "GLUTEN", "WHEAT", "MILK", "DAIRY", "LACTOSE" },
        { "BURRITO", 22, 11, 650, "GLUTEN", "WHEAT", "MILK", "DAIRY", "LACTOSE", "MEAT", "BEEF", "SOY" },
        { "VEGETABLE SOUP", 20, 9, 110, "SOY" }, { "CHICKEN NOODLE SOUP", 18, 10, 180, "GLUTEN", "WHEAT", "MEAT",
            "POULTRY", "EGGS" },
        { "SUSHI ROLL", 15, 13, 255, "FISH", "SOY", "SESAME", "EGGS" },
        { "CHICKEN WRAP", 18, 10, 450, "GLUTEN", "WHEAT", "MEAT", "POULTRY", "MILK", "DAIRY" },
        { "STEAK", 10, 28, 679, "MEAT", "BEEF" }, { "SALMON", 12, 24, 412, "FISH" },
        { "LOBSTER", 8, 35, 320, "SHELLFISH" }, { "SUSHI PLATTER", 10, 32, 500, "FISH", "SHELLFISH", "SOY", "SESAME",
            "EGGS" },
        { "RIBEYE", 8, 30, 720, "MEAT", "BEEF" }, { "VEGGIE BURGER", 20, 11, 390, "GLUTEN", "WHEAT", "SOY", "SESAME" },
        { "TOFU BOWL", 18, 12, 380, "SOY", "SESAME" }, { "QUINOA SALAD", 15, 13, 350 },
        { "HUMMUS WRAP", 20, 9, 420, "GLUTEN", "WHEAT", "SESAME" },
        { "CHOCOLATE CAKE", 12, 7, 450, "GLUTEN", "WHEAT", "MILK", "DAIRY", "LACTOSE", "EGGS", "SOY" },
        { "ICE CREAM", 25, 6, 270, "MILK", "DAIRY", "LACTOSE", "EGGS" },
        { "COOKIES", 30, 5, 160, "GLUTEN", "WHEAT", "MILK", "DAIRY", "EGGS", "SOY", "TREE-NUTS", "PEANUTS" },
        { "FRUIT SALAD", 20, 8, 130 } };

    private SeedMenu() {
    }

    public static List<Food> foods() {
        final List<Food> foods = new ArrayList<>();
        for (int i = 0; i < ROWS.length; i++) {
            final Object[] row = ROWS[i];
            final List<String> tags = new ArrayList<>();
            for (int t = 4; t < row.length; t++) {
                tags.add((String) row[t]);
            }
            final Food food = new Food((String) row[0], (Integer) row[1], (Integer) row[2], tags);
            food.setId((long) (i + 1));
            food.setCalories((Integer) row[3]);
            food.setMealTypes(FoodSeer.constant.SeedMealTypes.forDish(food.getFoodName()));
            foods.add(food);
        }
        return foods;
    }

    public static Food byName(final List<Food> foods, final String name) {
        return foods.stream().filter(f -> f.getFoodName().equals(name)).findFirst().orElseThrow();
    }

    static List<String> names(final List<Dish> dishes) {
        return dishes.stream().map(Dish::name).toList();
    }

    static List<Object> list(final Object... items) {
        return Arrays.asList(items);
    }
}
