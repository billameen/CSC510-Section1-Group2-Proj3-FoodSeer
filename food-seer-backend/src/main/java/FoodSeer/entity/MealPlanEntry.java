package FoodSeer.entity;

import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * One dish in one meal of a {@link MealPlan}. A meal holds 1 to 3 of these (a
 * main, a side and a drink).
 *
 * The name, calories and price are copied when the dish is planned, like
 * {@link OrderLine}, so the plan reads the same if the menu changes later.
 * Locked, ordered and eaten describe the whole meal and are kept on each of
 * its dishes.
 */
@Entity
@Table ( name = "meal_plan_entries", indexes = @Index ( name = "idx_meal_plan_entries_plan",
        columnList = "plan_id" ) )
public class MealPlanEntry {

    @Id
    @GeneratedValue ( strategy = GenerationType.IDENTITY )
    private Long id;

    @ManyToOne ( fetch = FetchType.LAZY, optional = false )
    @JoinColumn ( name = "plan_id", nullable = false )
    private MealPlan plan;

    /** The day of the meal. */
    @Column ( name = "meal_date", nullable = false )
    private LocalDate date;

    /** BREAKFAST, LUNCH or DINNER. */
    @Column ( name = "meal_type", nullable = false, length = 20 )
    private String mealType;

    /** Order of the dish within its meal, from 0. */
    @Column ( name = "dish_position", nullable = false )
    private int position;

    /** The menu food this dish is. No foreign key: the copy below stands on its own. */
    @Column ( name = "food_id", nullable = false )
    private Long foodId;

    @Column ( name = "food_name", nullable = false )
    private String foodName;

    @Column ( name = "calories", nullable = false )
    private int calories;

    @Column ( name = "price", nullable = false )
    private int price;

    /** True if the customer pinned this meal; regenerating keeps it. */
    @Column ( name = "locked", nullable = false )
    private boolean locked;

    /** The order placed for this meal, or null. */
    @Column ( name = "order_id" )
    private Long orderId;

    /** True once the customer marked the meal as eaten. */
    @Column ( name = "eaten", nullable = false )
    private boolean eaten;

    /**
     * For Hibernate.
     */
    public MealPlanEntry () {
    }

    /**
     * Copies a dish into a meal.
     *
     * @param date
     *            the day
     * @param mealType
     *            BREAKFAST, LUNCH or DINNER
     * @param position
     *            order within the meal
     * @param food
     *            the dish as it is on the menu now
     */
    public MealPlanEntry ( final LocalDate date, final String mealType, final int position, final Food food ) {
        this.date = date;
        this.mealType = mealType;
        this.position = position;
        this.foodId = food.getId();
        this.foodName = food.getFoodName();
        this.calories = food.getCalories() == null ? 0 : food.getCalories();
        this.price = food.getPrice();
    }

    public Long getId () {
        return id;
    }

    public void setId ( final Long id ) {
        this.id = id;
    }

    public MealPlan getPlan () {
        return plan;
    }

    public void setPlan ( final MealPlan plan ) {
        this.plan = plan;
    }

    public LocalDate getDate () {
        return date;
    }

    public void setDate ( final LocalDate date ) {
        this.date = date;
    }

    public String getMealType () {
        return mealType;
    }

    public void setMealType ( final String mealType ) {
        this.mealType = mealType;
    }

    public int getPosition () {
        return position;
    }

    public void setPosition ( final int position ) {
        this.position = position;
    }

    public Long getFoodId () {
        return foodId;
    }

    public void setFoodId ( final Long foodId ) {
        this.foodId = foodId;
    }

    public String getFoodName () {
        return foodName;
    }

    public void setFoodName ( final String foodName ) {
        this.foodName = foodName;
    }

    public int getCalories () {
        return calories;
    }

    public void setCalories ( final int calories ) {
        this.calories = calories;
    }

    public int getPrice () {
        return price;
    }

    public void setPrice ( final int price ) {
        this.price = price;
    }

    public boolean isLocked () {
        return locked;
    }

    public void setLocked ( final boolean locked ) {
        this.locked = locked;
    }

    public Long getOrderId () {
        return orderId;
    }

    public void setOrderId ( final Long orderId ) {
        this.orderId = orderId;
    }

    public boolean isEaten () {
        return eaten;
    }

    public void setEaten ( final boolean eaten ) {
        this.eaten = eaten;
    }
}
