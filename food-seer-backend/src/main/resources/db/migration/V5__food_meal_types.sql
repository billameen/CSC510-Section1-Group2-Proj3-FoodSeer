-- V5: meal-type tags on foods (Milestone 7, weekly meal planner).
--
-- A dish may be tagged BREAKFAST, LUNCH and/or DINNER, so the planner never
-- puts a bagel at dinner. A dish with no tags may go in any meal. Staff edit
-- the tags in Inventory Management.
--
-- Mirrors Food.mealTypes (@ElementCollection into food_meal_types), so
-- ddl-auto=validate passes.

create table food_meal_types (
    food_id bigint not null,
    meal_type varchar(20)
) engine=InnoDB;

alter table food_meal_types
   add constraint FK_food_meal_types_food
   foreign key (food_id)
   references foods (id);

-- Databases seeded before this migration get the same tags DataInitializer
-- gives a fresh one (FoodSeer.constant.SeedMealTypes), matched by name. On a
-- new database the foods table is still empty here and nothing is inserted.

insert into food_meal_types (food_id, meal_type)
    select id, 'BREAKFAST' from foods
    where food_name in ('COFFEE',
        'TEA',
        'BAGEL',
        'BANANA',
        'APPLE',
        'ORANGE JUICE',
        'YOGURT',
        'GRANOLA BAR');

insert into food_meal_types (food_id, meal_type)
    select id, 'LUNCH' from foods
    where food_name in ('COFFEE',
        'TEA',
        'BANANA',
        'APPLE',
        'TURKEY SANDWICH',
        'GARDEN SALAD',
        'CAESAR SALAD',
        'PASTA',
        'PIZZA SLICE',
        'BURRITO',
        'VEGETABLE SOUP',
        'CHICKEN NOODLE SOUP',
        'SUSHI ROLL',
        'CHICKEN WRAP',
        'VEGGIE BURGER',
        'TOFU BOWL',
        'QUINOA SALAD',
        'HUMMUS WRAP',
        'CHOCOLATE CAKE',
        'ICE CREAM');

insert into food_meal_types (food_id, meal_type)
    select id, 'DINNER' from foods
    where food_name in ('TEA',
        'GARDEN SALAD',
        'CAESAR SALAD',
        'PASTA',
        'PIZZA SLICE',
        'BURRITO',
        'VEGETABLE SOUP',
        'CHICKEN NOODLE SOUP',
        'SUSHI ROLL',
        'STEAK',
        'SALMON',
        'LOBSTER',
        'SUSHI PLATTER',
        'RIBEYE',
        'VEGGIE BURGER',
        'TOFU BOWL',
        'QUINOA SALAD',
        'CHOCOLATE CAKE',
        'ICE CREAM');
