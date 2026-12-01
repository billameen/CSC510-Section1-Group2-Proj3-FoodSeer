-- V7: one spelling for each budget tier (Milestone 1b, #19).
--
-- PUT /api/users/me/preferences now accepts only budget, moderate, premium or
-- no-limit (FoodSeer.constant.BudgetTier) and answers 400 for anything else.
-- Before that, any string was stored. Rather than make those customers hit an
-- error, map what they saved onto a tier here, and clear what can't be mapped
-- (no preference, which means no limit). The column itself doesn't change.

-- 'Premium ', 'NO_LIMIT', 'no limit' -> 'premium', 'no-limit', 'no-limit'
update users
   set cost_preference = replace(replace(lower(trim(cost_preference)), '_', '-'), ' ', '-')
 where cost_preference is not null;

update users set cost_preference = 'budget'   where cost_preference in ('low', 'cheap');
update users set cost_preference = 'moderate' where cost_preference in ('medium', 'mid');
update users set cost_preference = 'premium'  where cost_preference in ('high', 'expensive');
update users set cost_preference = 'no-limit' where cost_preference in ('none', 'nolimit', 'unlimited', 'any');

update users
   set cost_preference = null
 where cost_preference is not null
   and cost_preference not in ('budget', 'moderate', 'premium', 'no-limit');
