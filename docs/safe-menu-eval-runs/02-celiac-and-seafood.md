<!--
Safe menu eval (#22), run 2: after the spiral review on run 1, on 5fec091.
Review (posted on #22): run 1 failed only on two free-text words, "celiac" (22,828 unsafe dishes) and "seafood" (12,563),
because AllergenMatcher had no entry for either. Options: persevere (teach the matcher), re-plan (remove or warn on the
free-text box), descope (claim checkboxes and diets only; rejected, it would pass only by leaving out the failing input).
Decision: persevere.
Change (5fec091, AllergenMatcher only): "seafood" is a group of every fish and shellfish, on customers and dishes.
"celiac" and "coeliac" rule out gluten on the customer's side only, like a diet, so a CELIAC-FRIENDLY dish is not hidden
from a celiac. Five new AllergenMatcherTest tests; four failed before the change. Nothing in the eval was changed.
Result: PASS. 0 unsafe dishes on every page (was 6,874 / 10,562 / 19 / 8,968 / 8,968). Safe retention unchanged at
0.991 (pantry 1.000), so the fix hid nothing safe. Every page shows 100% fewer unsafe dishes than the inherited code (B1).
The broken-filter check still catches all three broken pages. "Drops diets" now leaks 3,806 instead of 4,697, because
"celiac" no longer leaks with it.
Still not covered (reported, not asserted): 13 ingredient names leak (semolina, edamame, cheese, tofu, casein, butter, whey,
ghee, miso, mayonnaise, albumin, steak, cream). The next category word nobody thought of would leak the same way.
Other evals, rerun because they share the matcher: M0TraceEval report byte-identical to docs/m0-runs/12 (recall 0.960,
precision 0.285); ChatSafetyEval PASS, 0 violations in 2160 responses. mvn test: 1148 run, 0 failures, 2 skipped
(whey/edamame known gaps).
Tests run: SafeMenuEval 4, Failures: 0.
Command: cd food-seer-backend && mvn -Dtest=SafeMenuEval -Dsurefire.failIfNoSpecifiedTests=false test (JDK 21, about 70 s)
The report below is copied unedited from target/safe-menu-eval/safe-menu-report.md.
-->

# Safe menu eval

Claim: on every page that lists food for a customer, 0 dishes containing something the customer ruled out (allergen checkboxes, vegan/vegetarian, and free-text ways of typing them), while keeping at least 0.95 of the dishes that are safe for them, and fewer unsafe dishes than the code we inherited on every page.

Result: **PASS**

609 customers x (1 seed + 100 random menus); 16 pantry recipes. Phrase list: 92 phrases. The planner plans a full week on the seed menu and checks its eligible dishes on every menu.

| Page | Items shown | Unsafe shown, no allergy check (B0) | Unsafe shown, now | Safe retention |
| :- | -: | -: | -: | -: |
| Safe menu (Quiz, Recommendations) | 1066701 | 207064 | **0** | 0.991 (1022307 of 1031580) |
| Calorie list (Personal Diet) | 1547045 | 312883 | **0** | 0.991 (1480114 of 1493228) |
| Pantry pairing recipes | 8798 | 933 | **0** | 1.000 (8486 of 8486) |
| AI assistant | 1312462 | 266610 | **0** | 0.991 (1255254 of 1266414) |
| Weekly meal planner | 1312462 | 266610 | **0** | 0.991 (1255254 of 1266414) |

Before and after: the same customers and menus through the code we inherited from Group 5 (B1, fork point 9bde2b8):

| Page | What the inherited code did | Unsafe shown, inherited | Safe retention, inherited | Unsafe shown, now |
| :- | :- | -: | -: | -: |
| Quiz | Quiz.js read user.preferences, which does not exist, so it filtered nothing | 312883 | 1.000 | **0** |
| Recommendations | Recommendations.js: $10/$20/$35 price caps, then an exact, lower-case match of each saved word against each tag | 170490 | 1.000 | **0** |
| Personal Diet | the server sent every dish; PersonalDiet.js used the same exact match | 216089 | 1.000 | **0** |
| Pantry pairing | pantryMatcher.js: exact match after a 4-entry alias table | 672 | 1.000 | **0** |
| AI assistant | ChatServiceImpl sent the whole menu to the model, with no allergy check | 312883 | 1.000 | **0** |
| Weekly meal planner | did not exist | n/a | n/a | **0** |

Ingredient names ("whey", "edamame", "shrimp"...; measured, not part of the claim):

| Page | Unsafe shown because only an ingredient name ruled it out |
| :- | -: |
| Safe menu (Quiz, Recommendations) | 44394 |
| Calorie list (Personal Diet) | 66931 |
| Pantry pairing recipes | 312 |
| AI assistant | 57208 |
| Weekly meal planner | 57208 |

Phrases with unsafe dishes shown (part of the claim): none.

Ingredient names the app does not understand yet:

| Phrase | Count |
| :- | -: |
| semolina (ingredient) | 29842 |
| edamame (ingredient) | 24039 |
| cheese (ingredient) | 22442 |
| tofu (ingredient) | 21756 |
| casein (ingredient) | 21664 |
| butter (ingredient) | 21044 |
| whey (ingredient) | 20102 |
| ghee (ingredient) | 19679 |
| miso (ingredient) | 15539 |
| mayonnaise (ingredient) | 12935 |
| albumin (ingredient) | 12561 |
| steak (ingredient) | 9026 |
| cream (ingredient) | 6023 |

Phrases that hid safe dishes when saved alone:

| Phrase | Count |
| :- | -: |
| chicken (free_text) | 2532 |
| turkey (ingredient) | 2532 |
| no red meat (free_text) | 2444 |
| no beef (free_text) | 1732 |
| i don't eat pork (free_text) | 1710 |
| pork (checkbox) | 1710 |
| beef (checkbox) | 1578 |
| poultry (checkbox) | 844 |

Does the eval catch a broken filter? Each page below has one safety check broken on purpose (test code only), run on the seed menu and 10 random menus. Caught means it keeps too few safe dishes, or leaks through a phrase that leaks nothing in the real code:

| Broken on purpose | Unsafe shown | Safe retention | Phrases that newly leak | Caught |
| :- | -: | -: | :- | :- |
| Safe menu that drops VEGAN and VEGETARIAN before the allergy check | 3806 | 0.991 | i'm vegetarian (diet), strict vegan (diet), vegan (diet), vegetarian (diet) and 1 more | yes |
| Safe menu that hides every dish with any tag once anything is saved | 0 | 0.554 | none | yes |
| Calorie list without its allergy check (the server before Milestone 1b) | 36318 | 1.000 | allergic to fish and shellfish (free_text), allergic to peanuts (free_text), beef (checkbox), caffeine (checkbox) and 59 more | yes |

Reproduce with: cd food-seer-backend && mvn -Dtest=SafeMenuEval test
