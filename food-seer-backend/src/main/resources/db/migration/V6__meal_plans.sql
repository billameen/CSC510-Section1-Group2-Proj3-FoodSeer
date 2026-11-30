-- V6: weekly meal plans (Milestone 7).
--
-- meal_plans holds one customer's plan for one week and the rules it was
-- planned with; meal_plan_entries holds one row per planned dish (a meal is 1
-- to 3 rows). Entries copy the dish's name, calories and price, like
-- order_lines, so food_id has no foreign key.
--
-- Mirrors MealPlan and MealPlanEntry, so ddl-auto=validate passes.

create table meal_plans (
    daily_calorie_target integer not null,
    max_repeats integer not null,
    weekly_price_cap integer,
    week_start date not null,
    created_at datetime(6) not null,
    id bigint not null auto_increment,
    seed bigint not null,
    user_id bigint not null,
    skip_meals varchar(60),
    avoid_food_ids varchar(500),
    prefer_food_ids varchar(500),
    summary varchar(1000),
    primary key (id)
) engine=InnoDB;

create table meal_plan_entries (
    calories integer not null,
    dish_position integer not null,
    eaten bit not null,
    locked bit not null,
    meal_date date not null,
    price integer not null,
    food_id bigint not null,
    id bigint not null auto_increment,
    order_id bigint,
    plan_id bigint not null,
    meal_type varchar(20) not null,
    food_name varchar(255) not null,
    primary key (id)
) engine=InnoDB;

alter table meal_plans
   add constraint uk_meal_plans_user_week unique (user_id, week_start);

create index idx_meal_plan_entries_plan
   on meal_plan_entries (plan_id);

alter table meal_plans
   add constraint FK_meal_plans_user
   foreign key (user_id)
   references users (id);

alter table meal_plan_entries
   add constraint FK_meal_plan_entries_plan
   foreign key (plan_id)
   references meal_plans (id);
