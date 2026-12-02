"""Use Case #14 -- Get a food recommendation.

In Project 1 FoodSeer had no recommendation endpoint: Recommendations.js pulled
the whole menu and filtered it in the browser with exact matching, and these
tests ran a port of that filter to show what it got wrong.

Since Milestone 1b (#19) the server decides. GET /api/foods/safe applies the
customer's saved restrictions with the backend's allergen matcher (plurals,
groups such as "nuts", and diets such as "vegan"), their budget tier and stock,
and every page that lists food shows what it returns. So these tests register a
real customer, save their preferences and ask the server, with no copy of any
filter in Python.

GET /api/foods is still the unfiltered menu that staff and the inventory page
use; test_the_food_api_applies_no_preferences_of_its_own records that.
"""

import pytest

from api_helpers import (
    api_request,
    admin_token,
    register_and_login,
    require_backend,
    unique_name,
)


def safe_menu_names(cost_preference, dietary_restrictions):
    """Register a customer with these preferences and return the names on their safe menu."""
    _, customer = register_and_login("customer", "safe")
    set_preferences(customer, cost_preference, dietary_restrictions)

    status, menu = api_request("GET", "/api/foods/safe", token=customer)
    assert status == 200, menu
    return [food["foodName"] for food in menu["foods"]]


@pytest.fixture(scope="module", autouse=True)
def backend():
    require_backend()


@pytest.fixture(scope="module")
def admin():
    return admin_token()


@pytest.fixture
def menu_item(admin):
    created = []

    def add(price=12, allergies=None):
        food = {
            "foodName": unique_name("rec_food"),
            "amount": 5,
            "price": price,
            "allergies": allergies or [],
        }
        status, body = api_request("POST", "/api/foods", food, token=admin)
        assert status == 200, body
        created.append(body)
        return body

    yield add

    for food in created:
        api_request("DELETE", f"/api/foods/{food['id']}", token=admin)


def set_preferences(token, cost, restrictions):
    status, body = api_request(
        "PUT",
        "/api/users/me/preferences",
        {"costPreference": cost, "dietaryRestrictions": restrictions},
        token=token,
    )
    assert status == 200, body
    return body


def test_a_customer_can_save_a_budget_and_a_restriction():
    """This proves the preconditions hold -- preferences are stored and read back."""
    _, customer = register_and_login("customer", "picky")

    saved = set_preferences(customer, "budget", "peanut")

    assert saved["costPreference"] == "budget"
    assert saved["dietaryRestrictions"] == "peanut"


def test_an_exactly_worded_restriction_hides_the_food(menu_item):
    """This proves step 4 works when the wording lines up."""
    food = menu_item(price=8, allergies=["peanut"])

    assert food["foodName"] not in safe_menu_names("no-limit", "peanut")


def test_a_food_without_the_allergen_is_still_shown(menu_item):
    """This proves the safe menu hides only what it must."""
    food = menu_item(price=8, allergies=["sesame"])

    assert food["foodName"] in safe_menu_names("no-limit", "peanut")


def test_a_plural_restriction_still_hides_the_food(menu_item):
    """This proves extension 4a, and it is the one that matters.

    A customer who wrote "peanuts" must not be shown a dish whose allergen is
    recorded as "peanut". (This failed in Project 1, when the browser compared
    the two with ===.)
    """
    food = menu_item(price=8, allergies=["peanut"])

    assert food["foodName"] not in safe_menu_names("no-limit", "peanuts"), (
        f"{food['foodName']} contains peanut but survived a 'peanuts' restriction"
    )


def test_a_broader_restriction_still_hides_the_food(menu_item):
    """This proves extension 4a again with a category rather than a plural.

    "nuts" covers "tree nuts". (This failed in Project 1: "nuts" does not
    equal "tree nuts".)
    """
    food = menu_item(price=8, allergies=["tree nuts"])

    assert food["foodName"] not in safe_menu_names("no-limit", "nuts"), (
        f"{food['foodName']} contains tree nuts but survived a 'nuts' restriction"
    )


def test_premium_customers_can_see_the_whole_menu(menu_item):
    """This proves extension 3b.

    Premium has no price cap. (This failed in Project 1, when premium was
    capped at $35 and hid a $40 dish.)
    """
    expensive = menu_item(price=40)

    assert expensive["foodName"] in safe_menu_names("premium", ""), (
        "the premium tier hid a dish it should have shown"
    )


def test_a_budget_customer_is_not_shown_an_expensive_dish(menu_item):
    """This proves step 3: the budget tier ($10) is applied on the server too."""
    expensive = menu_item(price=15)

    assert expensive["foodName"] not in safe_menu_names("budget", "")


def test_the_food_api_applies_no_preferences_of_its_own(menu_item):
    """This proves extension 5a for GET /api/foods.

    Expected to fail, and it stays that way on purpose. GET /api/foods is the
    whole menu, which staff and the inventory page need, so it still hands the
    peanut dish to a peanut-allergic customer. Customers' pages use
    GET /api/foods/safe instead; the next test shows that one hides the dish.
    """
    food = menu_item(price=8, allergies=["peanut"])
    _, customer = register_and_login("customer", "allergic")
    set_preferences(customer, "budget", "peanut")

    status, menu = api_request("GET", "/api/foods", token=customer)
    assert status == 200, menu

    returned = [item["foodName"] for item in menu]
    assert food["foodName"] not in returned, (
        "the API returned a dish the customer is allergic to -- "
        "any client that skips the browser filter shows it"
    )


def test_the_safe_menu_applies_the_customers_preferences(menu_item):
    """This proves extension 5a is closed for customers: GET /api/foods/safe filters on the server.

    The same customer and dish as the test above, through the endpoint every
    customer page now uses.
    """
    food = menu_item(price=8, allergies=["peanut"])
    _, customer = register_and_login("customer", "allergic")
    set_preferences(customer, "budget", "peanut")

    status, menu = api_request("GET", "/api/foods/safe", token=customer)
    assert status == 200, menu

    returned = [item["foodName"] for item in menu["foods"]]
    assert food["foodName"] not in returned, "the safe menu returned a dish the customer is allergic to"
    assert menu["hiddenForAllergens"] >= 1
