package FoodSeer.controller;

import java.time.LocalDate;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import FoodSeer.dto.MealLockDto;
import FoodSeer.dto.MealMoveDto;
import FoodSeer.dto.MealPlanDto;
import FoodSeer.dto.MealPlanRequestDto;
import FoodSeer.dto.MealPlanTweakDto;
import FoodSeer.dto.MealPlanTweakRequestDto;
import FoodSeer.service.MealPlanService;

/**
 * Weekly meal planner (Milestone 7). Customers only; every call works on the
 * signed-in customer's own plan, and another customer's plan id is a 404.
 * Dates are ISO days such as 2026-12-02; meal types are BREAKFAST, LUNCH or
 * DINNER in any case.
 */
@CrossOrigin("*")
@RestController
@RequestMapping("/api/meal-plans")
public class MealPlanController {

    @Autowired
    private MealPlanService mealPlanService;

    /**
     * Plans a week, or replans it keeping locked, ordered and eaten meals.
     *
     * @param request
     *            the week and rules; may be empty
     * @return the plan
     */
    @PreAuthorize("hasRole('CUSTOMER')")
    @PostMapping
    public ResponseEntity<MealPlanDto> generate(@RequestBody(required = false) final MealPlanRequestDto request) {
        return ResponseEntity.ok(mealPlanService.generate(request));
    }

    /**
     * @param weekStart
     *            any day of the week; this week if missing
     * @return the customer's plan for that week, or 404
     */
    @PreAuthorize("hasRole('CUSTOMER')")
    @GetMapping("/current")
    public ResponseEntity<MealPlanDto> current(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) final LocalDate weekStart) {
        return ResponseEntity.ok(mealPlanService.current(weekStart));
    }

    /**
     * Picks different dishes for one meal.
     *
     * @param id
     *            the plan
     * @param date
     *            the day
     * @param mealType
     *            the meal
     * @return the plan
     */
    @PreAuthorize("hasRole('CUSTOMER')")
    @PostMapping("/{id}/meals/{date}/{mealType}/swap")
    public ResponseEntity<MealPlanDto> swap(@PathVariable final Long id,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) final LocalDate date,
            @PathVariable final String mealType) {
        return ResponseEntity.ok(mealPlanService.swap(id, date, mealType));
    }

    /**
     * Pins or unpins one meal.
     *
     * @param id
     *            the plan
     * @param date
     *            the day
     * @param mealType
     *            the meal
     * @param body
     *            {"locked": true} or {"locked": false}
     * @return the plan
     */
    @PreAuthorize("hasRole('CUSTOMER')")
    @PutMapping("/{id}/meals/{date}/{mealType}/lock")
    public ResponseEntity<MealPlanDto> lock(@PathVariable final Long id,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) final LocalDate date,
            @PathVariable final String mealType, @RequestBody final MealLockDto body) {
        return ResponseEntity.ok(mealPlanService.lock(id, date, mealType, body.locked()));
    }

    /**
     * Makes this meal trade places with another one, if the rules still hold.
     *
     * @param id
     *            the plan
     * @param date
     *            the day
     * @param mealType
     *            the meal
     * @param body
     *            the other meal
     * @return the plan
     */
    @PreAuthorize("hasRole('CUSTOMER')")
    @PostMapping("/{id}/meals/{date}/{mealType}/move")
    public ResponseEntity<MealPlanDto> move(@PathVariable final Long id,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) final LocalDate date,
            @PathVariable final String mealType, @RequestBody final MealMoveDto body) {
        return ResponseEntity.ok(mealPlanService.move(id, date, mealType, body.toDate(), body.toMealType()));
    }

    /**
     * Orders one meal through the normal order path.
     *
     * @param id
     *            the plan
     * @param date
     *            the day
     * @param mealType
     *            the meal
     * @return the plan, with the order id on that meal
     */
    @PreAuthorize("hasRole('CUSTOMER')")
    @PostMapping("/{id}/meals/{date}/{mealType}/order")
    public ResponseEntity<MealPlanDto> orderMeal(@PathVariable final Long id,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) final LocalDate date,
            @PathVariable final String mealType) {
        return ResponseEntity.ok(mealPlanService.orderMeal(id, date, mealType));
    }

    /**
     * Orders every meal of one day that is not ordered yet, as one order.
     *
     * @param id
     *            the plan
     * @param date
     *            the day
     * @return the plan
     */
    @PreAuthorize("hasRole('CUSTOMER')")
    @PostMapping("/{id}/days/{date}/order")
    public ResponseEntity<MealPlanDto> orderDay(@PathVariable final Long id,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) final LocalDate date) {
        return ResponseEntity.ok(mealPlanService.orderDay(id, date));
    }

    /**
     * Marks one of today's meals as eaten and logs it for Personal Diet.
     *
     * @param id
     *            the plan
     * @param date
     *            today
     * @param mealType
     *            the meal
     * @return the plan
     */
    @PreAuthorize("hasRole('CUSTOMER')")
    @PostMapping("/{id}/meals/{date}/{mealType}/eaten")
    public ResponseEntity<MealPlanDto> markEaten(@PathVariable final Long id,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) final LocalDate date,
            @PathVariable final String mealType) {
        return ResponseEntity.ok(mealPlanService.markEaten(id, date, mealType));
    }

    /**
     * Changes the plan's settings from a request in plain words ("cheaper, no
     * fish"). The chat model only reads the request; the server checks every
     * setting and plans the week itself. 503 if the model is down, with the
     * plan unchanged; every other planner call works without the model.
     *
     * @param id
     *            the plan
     * @param body
     *            {"message": "..."}
     * @return the plan and what changed
     */
    @PreAuthorize("hasRole('CUSTOMER')")
    @PostMapping("/{id}/tweak")
    public ResponseEntity<MealPlanTweakDto> tweak(@PathVariable final Long id,
            @RequestBody final MealPlanTweakRequestDto body) {
        return ResponseEntity.ok(mealPlanService.tweak(id, body == null ? null : body.message()));
    }
}
