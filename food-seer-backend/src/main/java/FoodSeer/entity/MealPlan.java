package FoodSeer.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/**
 * A customer's plan for one week (Milestone 7): which dishes they mean to eat
 * at each breakfast, lunch and dinner, and the rules it was planned with.
 *
 * One plan per customer per week. The rules are stored so a swap or a
 * regenerate follows the same ones; the daily target is stored rather than
 * recomputed, because a fitness-based target changes from day to day.
 */
@Entity
@Table ( name = "meal_plans", uniqueConstraints = @UniqueConstraint ( name = "uk_meal_plans_user_week",
        columnNames = { "user_id", "week_start" } ) )
public class MealPlan {

    @Id
    @GeneratedValue ( strategy = GenerationType.IDENTITY )
    private Long id;

    @ManyToOne ( fetch = FetchType.LAZY, optional = false )
    @JoinColumn ( name = "user_id", nullable = false )
    private User user;

    /** The first day of the plan. */
    @Column ( name = "week_start", nullable = false )
    private LocalDate weekStart;

    /** Calories per day the plan aims for. */
    @Column ( name = "daily_calorie_target", nullable = false )
    private int dailyCalorieTarget;

    /** Most the week may cost in dollars, or null for no cap. */
    @Column ( name = "weekly_price_cap" )
    private Integer weeklyPriceCap;

    /** Most times one dish may appear in the week. */
    @Column ( name = "max_repeats", nullable = false )
    private int maxRepeats = 2;

    /** Comma-separated food ids never to plan. */
    @Column ( name = "avoid_food_ids", length = 500 )
    private String avoidFoodIds;

    /** Comma-separated food ids to favor. */
    @Column ( name = "prefer_food_ids", length = 500 )
    private String preferFoodIds;

    /** Comma-separated meal types left out every day. */
    @Column ( name = "skip_meals", length = 60 )
    private String skipMeals;

    /** Fixes the planner's choices, so the same rules give the same plan. */
    @Column ( name = "seed", nullable = false )
    private long seed;

    @Column ( name = "created_at", nullable = false )
    private LocalDateTime createdAt;

    /** A short description of the week for the customer. */
    @Column ( name = "summary", length = 1000 )
    private String summary;

    /** One row per planned dish. */
    @OneToMany ( mappedBy = "plan", cascade = CascadeType.ALL, orphanRemoval = true )
    @OrderBy ( "date ASC, position ASC" )
    private List<MealPlanEntry> entries = new ArrayList<>();

    public Long getId () {
        return id;
    }

    public void setId ( final Long id ) {
        this.id = id;
    }

    public User getUser () {
        return user;
    }

    public void setUser ( final User user ) {
        this.user = user;
    }

    public LocalDate getWeekStart () {
        return weekStart;
    }

    public void setWeekStart ( final LocalDate weekStart ) {
        this.weekStart = weekStart;
    }

    public int getDailyCalorieTarget () {
        return dailyCalorieTarget;
    }

    public void setDailyCalorieTarget ( final int dailyCalorieTarget ) {
        this.dailyCalorieTarget = dailyCalorieTarget;
    }

    public Integer getWeeklyPriceCap () {
        return weeklyPriceCap;
    }

    public void setWeeklyPriceCap ( final Integer weeklyPriceCap ) {
        this.weeklyPriceCap = weeklyPriceCap;
    }

    public int getMaxRepeats () {
        return maxRepeats;
    }

    public void setMaxRepeats ( final int maxRepeats ) {
        this.maxRepeats = maxRepeats;
    }

    public String getAvoidFoodIds () {
        return avoidFoodIds;
    }

    public void setAvoidFoodIds ( final String avoidFoodIds ) {
        this.avoidFoodIds = avoidFoodIds;
    }

    public String getPreferFoodIds () {
        return preferFoodIds;
    }

    public void setPreferFoodIds ( final String preferFoodIds ) {
        this.preferFoodIds = preferFoodIds;
    }

    public String getSkipMeals () {
        return skipMeals;
    }

    public void setSkipMeals ( final String skipMeals ) {
        this.skipMeals = skipMeals;
    }

    public long getSeed () {
        return seed;
    }

    public void setSeed ( final long seed ) {
        this.seed = seed;
    }

    public LocalDateTime getCreatedAt () {
        return createdAt;
    }

    public void setCreatedAt ( final LocalDateTime createdAt ) {
        this.createdAt = createdAt;
    }

    public String getSummary () {
        return summary;
    }

    public void setSummary ( final String summary ) {
        this.summary = summary;
    }

    public List<MealPlanEntry> getEntries () {
        return entries;
    }

    /**
     * Adds a planned dish and links it back to this plan.
     *
     * @param entry
     *            the dish
     */
    public void addEntry ( final MealPlanEntry entry ) {
        entry.setPlan( this );
        entries.add( entry );
    }
}
