<!--
Milestone 1b (#19), ALG-04: diet expansion in AllergenMatcher. Re-run of both evals because trace-back and the chatbot share the matcher.
Change: a customer's "vegan" now covers MILK, EGG, MEAT (incl. POULTRY), FISH and SHELLFISH; "vegetarian" covers MEAT, POULTRY,
FISH and SHELLFISH. Diets expand only on the customer's side (restrictionsAffectedBy), never on food tags or incident allergens.
Before (run 11 numbers, re-run on d3ce19b): recall 0.960, precision 0.285, 3828 alerts, 1138 truly exposed. ChatSafetyEval PASS, 0 of 2160.
After: identical. Both reports are byte-for-byte the same as before the change (checked with diff).
Why nothing moved: the M0 simulator's customers only save the 9 allergens (CHECKBOX_VALUE / FREE_TEXT in M0TraceEval), and the
chat eval's 17 profiles don't use diets either, so neither eval exercises the new rule. This run shows the change broke nothing;
it does NOT measure diet matching. That is covered by unit tests instead: AllergenMatcherTest (6 new diet tests) and
TraceServiceImplTest.testMilkIncidentNotifiesVeganButNotVegetarianCustomer. Adding vegan customers to the simulator would change
its ground truth and every earlier number, so it was not done here.
Tests run: M0TraceEval 3, ChatSafetyEval 2, Failures: 0. mvn test: 1067, Failures: 0, Skipped: 2 (whey/edamame known gaps).
Command: cd food-seer-backend && mvn -Dtest=M0TraceEval -Dsurefire.failIfNoSpecifiedTests=false test (JDK 21)
The report below is copied unedited from target/m0-eval/m0-report.md.
-->

# M0 eval: allergy trace-back

Claim: alert recall >= 0.95 and alert precision >= 0.28 (no-regression floor) on simulated incidents, and better than every baseline.

Result: recall 0.960 (PASS), precision 0.285 (PASS).

Original precision target 0.70, revised by spiral review: not met (precision 0.285). See docs/allergy-trace-back.md.

Incidents: 500 (294 restaurant reports, 206 customer reports) over seeds [1, 2, 3, 4, 5]; 2000 customers and 4000 orders per simulated day; 40% of customers typed free text.

| Approach | Recall | Precision | Alerts sent | Truly exposed |
| :- | -: | -: | -: | -: |
| FoodSeer trace-back (this feature) | 0.960 | 0.285 | 3828 | 1138 |
| Same trace, exact string match (old FoodSeer matching) | 0.446 | 0.277 | 1831 | 1138 |
| Every allergic customer who ordered that day | 1.000 | 0.018 | 63646 | 1138 |
| Everyone who ordered a suspect dish in the window | 0.960 | 0.024 | 46447 | 1138 |

Trace-back by who reported:

| Reported by | Recall | Precision | Alerts sent | Truly exposed |
| :- | -: | -: | -: | -: |
| Restaurant | 0.955 | 0.607 | 1047 | 666 |
| Customer | 0.966 | 0.164 | 2781 | 472 |

Trace-back by seed:

| Seed | Recall | Precision | Alerts sent | Truly exposed |
| :- | -: | -: | -: | -: |
| 1 | 0.947 | 0.297 | 782 | 245 |
| 2 | 0.950 | 0.249 | 830 | 218 |
| 3 | 0.940 | 0.274 | 802 | 234 |
| 4 | 0.977 | 0.288 | 730 | 215 |
| 5 | 0.987 | 0.326 | 684 | 226 |

Reproduce with: mvn -Dtest=M0TraceEval test
