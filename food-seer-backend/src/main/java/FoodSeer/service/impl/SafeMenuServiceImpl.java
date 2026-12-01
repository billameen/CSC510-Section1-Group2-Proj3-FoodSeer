package FoodSeer.service.impl;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import FoodSeer.constant.BudgetTier;
import FoodSeer.dto.FoodDto;
import FoodSeer.dto.SafeMenuDto;
import FoodSeer.dto.SafetyCheckDto;
import FoodSeer.entity.Food;
import FoodSeer.entity.User;
import FoodSeer.mapper.FoodMapper;
import FoodSeer.repositories.FoodRepository;
import FoodSeer.service.MenuSafety;
import FoodSeer.service.MenuSafety.HiddenReason;
import FoodSeer.service.SafeMenuService;

/**
 * Filters the active menu for one customer with {@link MenuSafety}.
 */
@Service
public class SafeMenuServiceImpl implements SafeMenuService {

    private final FoodRepository foodRepository;

    /**
     * @param foodRepository
     *            reads the active menu
     */
    public SafeMenuServiceImpl(final FoodRepository foodRepository) {
        this.foodRepository = foodRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public SafeMenuDto getSafeMenuFor(final User user) {
        final String restrictions = user.getDietaryRestrictions();
        // fromStored never throws: a value saved before tiers were checked is no limit
        final BudgetTier tier = BudgetTier.fromStored(user.getCostPreference());

        final List<Food> menu = foodRepository.findByActiveTrue();
        final List<FoodDto> shown = new ArrayList<>();
        final Map<HiddenReason, Integer> hidden = new EnumMap<>(HiddenReason.class);
        for (final Food food : menu) {
            final HiddenReason reason = MenuSafety.whyHidden(food, restrictions, tier);
            if (reason == null) {
                shown.add(FoodMapper.mapToFoodDto(food));
            } else {
                hidden.merge(reason, 1, Integer::sum);
            }
        }
        return new SafeMenuDto(shown, menu.size(), hidden.getOrDefault(HiddenReason.ALLERGEN, 0),
                hidden.getOrDefault(HiddenReason.OUT_OF_STOCK, 0), hidden.getOrDefault(HiddenReason.OVER_BUDGET, 0),
                tier == null ? null : tier.value(), blankToNull(restrictions));
    }

    @Override
    public SafetyCheckDto checkTags(final User user, final Map<String, List<String>> tagsByKey) {
        if (tagsByKey == null || tagsByKey.isEmpty()) {
            throw new IllegalArgumentException("Send at least one item to check.");
        }
        if (tagsByKey.size() > MAX_ITEMS_PER_CHECK) {
            throw new IllegalArgumentException("Check at most " + MAX_ITEMS_PER_CHECK + " items at a time.");
        }
        final String restrictions = user.getDietaryRestrictions();
        final List<String> unsafe = tagsByKey.entrySet().stream()
                .filter(item -> !MenuSafety.tagsSafeFor(item.getValue(), restrictions)).map(Map.Entry::getKey)
                .sorted().toList();
        return new SafetyCheckDto(unsafe);
    }

    private static String blankToNull(final String text) {
        return text == null || text.isBlank() ? null : text;
    }
}
