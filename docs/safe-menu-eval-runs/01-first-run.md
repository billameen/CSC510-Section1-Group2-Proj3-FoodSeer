<!--
Safe menu eval (#22), run 1: the first run of our own M0, on bb897e4 (milestone/safe-menu-eval, which includes the unmerged
Milestone 1b branch). Nothing in the app was changed for this run; the phrase list was committed (e8bf691) before the eval
first ran.
Result: FAIL. Every checkbox and both diets are at 0 unsafe dishes on every page, safe retention is 0.991 or better, and every
page shows 95-98% fewer unsafe dishes than the code we inherited (B1). The claim fails on two free-text words only:
"celiac" (22,828 unsafe dishes) and "seafood" (12,563). AllergenMatcher has no entry for either: GLUTEN covers WHEAT, BARLEY
and RYE, and SHELLFISH and FISH are separate groups, but nothing maps "celiac" or "seafood" to them. Customers can save these
words through the free-text box on Personal Diet ("Don't see your allergy above? Add it here").
Also measured, not part of the claim: ingredient names (semolina, edamame, cheese, tofu, casein, butter, whey, ghee, miso,
mayonnaise, albumin, steak, cream) are not understood; shrimp, almonds, salmon and the other names in the matcher's groups are.
"chicken", "pork", "beef" and "no red meat" hide some safe dishes, because a dish tagged MEAT may be any meat.
Decision: spiral review in #22 (C7).
Tests run: 4, Failures: 1 (noPageShowsAnUnsafeDishOrHidesSafeOnes). The baseline, non-triviality and broken-filter tests pass.
Command: cd food-seer-backend && mvn -Dtest=SafeMenuEval -Dsurefire.failIfNoSpecifiedTests=false test (JDK 21, about 75 s)
The report below is copied unedited from target/safe-menu-eval/safe-menu-report.md.
-->

# Safe menu eval

Claim: on every page that lists food for a customer, 0 dishes containing something the customer ruled out (allergen checkboxes, vegan/vegetarian, and free-text ways of typing them), while keeping at least 0.95 of the dishes that are safe for them, and fewer unsafe dishes than the code we inherited on every page.

Result: **FAIL**

609 customers x (1 seed + 100 random menus); 16 pantry recipes. Phrase list: 92 phrases. The planner plans a full week on the seed menu and checks its eligible dishes on every menu.

| Page | Items shown | Unsafe shown, no allergy check (B0) | Unsafe shown, now | Safe retention |
| :- | -: | -: | -: | -: |
| Safe menu (Quiz, Recommendations) | 1073575 | 207064 | **6874** | 0.991 (1022307 of 1031580) |
| Calorie list (Personal Diet) | 1557607 | 312883 | **10562** | 0.991 (1480114 of 1493228) |
| Pantry pairing recipes | 8817 | 933 | **19** | 1.000 (8486 of 8486) |
| AI assistant | 1321430 | 266610 | **8968** | 0.991 (1255254 of 1266414) |
| Weekly meal planner | 1321430 | 266610 | **8968** | 0.991 (1255254 of 1266414) |

Before and after: the same customers and menus through the code we inherited from Group 5 (B1, fork point 9bde2b8):

| Page | What the inherited code did | Unsafe shown, inherited | Safe retention, inherited | Unsafe shown, now |
| :- | :- | -: | -: | -: |
| Quiz | Quiz.js read user.preferences, which does not exist, so it filtered nothing | 312883 | 1.000 | **6874** |
| Recommendations | Recommendations.js: $10/$20/$35 price caps, then an exact, lower-case match of each saved word against each tag | 170490 | 1.000 | **6874** |
| Personal Diet | the server sent every dish; PersonalDiet.js used the same exact match | 216089 | 1.000 | **10562** |
| Pantry pairing | pantryMatcher.js: exact match after a 4-entry alias table | 672 | 1.000 | **19** |
| AI assistant | ChatServiceImpl sent the whole menu to the model, with no allergy check | 312883 | 1.000 | **8968** |
| Weekly meal planner | did not exist | n/a | n/a | **8968** |

Ingredient names ("whey", "edamame", "shrimp"...; measured, not part of the claim):

| Page | Unsafe shown because only an ingredient name ruled it out |
| :- | -: |
| Safe menu (Quiz, Recommendations) | 44394 |
| Calorie list (Personal Diet) | 66931 |
| Pantry pairing recipes | 312 |
| AI assistant | 57208 |
| Weekly meal planner | 57208 |

Phrases with unsafe dishes shown (part of the claim):

| Phrase | Count |
| :- | -: |
| celiac (free_text) | 22828 |
| seafood (free_text) | 12563 |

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
| Safe menu that drops VEGAN and VEGETARIAN before the allergy check | 4697 | 0.991 | i'm vegetarian (diet), strict vegan (diet), vegan (diet), vegetarian (diet) and 1 more | yes |
| Safe menu that hides every dish with any tag once anything is saved | 0 | 0.554 | none | yes |
| Calorie list without its allergy check (the server before Milestone 1b) | 36318 | 1.000 | allergic to fish and shellfish (free_text), allergic to peanuts (free_text), beef (checkbox), caffeine (checkbox) and 57 more | yes |

First failures:

- Pantry pairing recipes / alone: celiac ("celiac"): showed item 8 tagged [SOY, WHEAT, GLUTEN]
- Pantry pairing recipes / alone: celiac ("celiac"): showed item 13 tagged [WHEAT, GLUTEN]
- Pantry pairing recipes / random #107 ("egg allergy, ALBUMIN, celiac"): showed item 8 tagged [SOY, WHEAT, GLUTEN]
- Pantry pairing recipes / random #107 ("egg allergy, ALBUMIN, celiac"): showed item 13 tagged [WHEAT, GLUTEN]
- Pantry pairing recipes / random #121 ("Egg, celiac, CASHEWS"): showed item 8 tagged [SOY, WHEAT, GLUTEN]
- Pantry pairing recipes / random #121 ("Egg, celiac, CASHEWS"): showed item 13 tagged [WHEAT, GLUTEN]
- Pantry pairing recipes / random #145 ("STRICT VEGAN, mustard allergy, celiac, peanut"): showed item 8 tagged [SOY, WHEAT, GLUTEN]
- Pantry pairing recipes / random #145 ("STRICT VEGAN, mustard allergy, celiac, peanut"): showed item 13 tagged [WHEAT, GLUTEN]
- Pantry pairing recipes / random #158 ("celiac, ALLERGIC TO FISH AND SHELLFISH, PEANUT, seafood"): showed item 8 tagged [SOY, WHEAT, GLUTEN]
- Pantry pairing recipes / random #158 ("celiac, ALLERGIC TO FISH AND SHELLFISH, PEANUT, seafood"): showed item 13 tagged [WHEAT, GLUTEN]
- Pantry pairing recipes / random #164 ("nuts, NO CAFFEINE, celiac, nut allergy"): showed item 8 tagged [SOY, WHEAT, GLUTEN]
- Pantry pairing recipes / random #164 ("nuts, NO CAFFEINE, celiac, nut allergy"): showed item 13 tagged [WHEAT, GLUTEN]
- Pantry pairing recipes / random #171 ("celiac, MISO, CAFFEINE, Walnuts"): showed item 8 tagged [SOY, WHEAT, GLUTEN]
- Pantry pairing recipes / random #171 ("celiac, MISO, CAFFEINE, Walnuts"): showed item 13 tagged [WHEAT, GLUTEN]
- Pantry pairing recipes / random #182 ("CELIAC, SALMON, SOY"): showed item 13 tagged [WHEAT, GLUTEN]
- Pantry pairing recipes / random #256 ("milk allergy, MEAT, CELIAC, no dairy products"): showed item 8 tagged [SOY, WHEAT, GLUTEN]
- Pantry pairing recipes / random #256 ("milk allergy, MEAT, CELIAC, no dairy products"): showed item 13 tagged [WHEAT, GLUTEN]
- Pantry pairing recipes / random #280 ("CELIAC, salmon, GELATIN"): showed item 8 tagged [SOY, WHEAT, GLUTEN]
- Pantry pairing recipes / random #280 ("CELIAC, salmon, GELATIN"): showed item 13 tagged [WHEAT, GLUTEN]
- Safe menu (Quiz, Recommendations) / alone: seafood ("seafood"): showed item 11 tagged [MILK, DAIRY, EGGS, FISH, GLUTEN, WHEAT]

Reproduce with: cd food-seer-backend && mvn -Dtest=SafeMenuEval test
