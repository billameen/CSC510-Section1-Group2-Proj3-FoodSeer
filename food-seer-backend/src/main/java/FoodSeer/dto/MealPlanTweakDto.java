package FoodSeer.dto;

import java.util.List;

/**
 * The result of asking the assistant to change a plan.
 *
 * @param plan
 *            the plan after the change (unchanged if nothing applied)
 * @param applied
 *            what changed, in words
 * @param ignored
 *            what the assistant asked for that was dropped, and why
 * @param summaryByAssistant
 *            true if the plan's summary was written by the assistant and
 *            passed the checks; false if it is the template
 */
public record MealPlanTweakDto(MealPlanDto plan, List<String> applied, List<String> ignored,
        boolean summaryByAssistant) {
}
