import React from 'react';
import { render, screen, waitFor } from '@testing-library/react';
import '@testing-library/jest-dom';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import PersonalDiet from './PersonalDiet';
import {
  getCurrentUser,
  getCalorieBudget,
  getFoodsWithinCalorieBudget,
  getAllergens,
  updateUserPreferences,
} from '../services/api';

jest.mock('../services/api', () => ({
  getCurrentUser: jest.fn(),
  logout: jest.fn(),
  getCalorieBudget: jest.fn(),
  getFoodsWithinCalorieBudget: jest.fn(),
  updateUserPreferences: jest.fn(),
  logMeal: jest.fn(),
  getAllergens: jest.fn(),
  createOrder: jest.fn(),
}));

const food = (id, foodName, allergies = [], calories = 300) => ({
  id,
  foodName,
  allergies,
  calories,
  price: 8,
  amount: 5,
});

const BUDGET = {
  caloriesBurnedToday: 400,
  fitnessDataTracked: true,
  dailyCalorieGoal: 2000,
  goalSet: true,
  caloriesConsumedToday: 0,
  loggedMealsToday: [],
  remainingCalories: 2400,
};

// What the server sends for a customer who saved "PEANUTS": it has already
// left out the peanut dishes and says how many.
const recommendation = (foods, excludedForAllergens) => ({
  foods,
  budget: BUDGET,
  budgetApplied: true,
  excludedForMissingCalories: 0,
  excludedForAllergens,
});

const customer = (dietaryRestrictions) => ({
  id: 7,
  username: 'dieter',
  role: 'ROLE_CUSTOMER',
  costPreference: 'no-limit',
  dietaryRestrictions,
  dailyCalorieGoal: 2000,
});

const renderPage = () =>
  render(
    <MemoryRouter>
      <PersonalDiet />
    </MemoryRouter>,
  );

describe('PersonalDiet', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    getCalorieBudget.mockResolvedValue(BUDGET);
    getAllergens.mockResolvedValue(['PEANUTS', 'MILK', 'EGGS']);
    updateUserPreferences.mockResolvedValue({});
  });

  test('shows the dishes the server picked and its allergy count, without filtering them again', async () => {
    getCurrentUser.mockResolvedValue(customer('MILK'));
    // The server never sends a MILK dish to a MILK customer. Sending one here
    // shows the page has no allergy check of its own left to hide it: what
    // the server returns is what the customer sees.
    getFoodsWithinCalorieBudget.mockResolvedValue(
      recommendation([food(1, 'GARDEN SALAD'), food(2, 'MILK CAKE', ['MILK'])], 3),
    );

    renderPage();

    expect(await screen.findByText('GARDEN SALAD')).toBeInTheDocument();
    expect(screen.getByText('MILK CAKE')).toBeInTheDocument();
    expect(
      screen.getByText(/3 menu item\(s\) are excluded for matching your saved allergies or diet/),
    ).toBeInTheDocument();
    expect(screen.queryByText(/Save your allergies to update this list/)).not.toBeInTheDocument();
  });

  test('offers the vegan and vegetarian diets and shows a saved diet as ticked, not as a custom allergy', async () => {
    getCurrentUser.mockResolvedValue(customer('PEANUTS, VEGAN'));
    getFoodsWithinCalorieBudget.mockResolvedValue(
      recommendation([food(1, 'TOFU BOWL', ['SOY'])], 18),
    );

    renderPage();

    expect(await screen.findByRole('checkbox', { name: 'VEGAN' })).toBeChecked();
    expect(screen.getByRole('checkbox', { name: 'VEGETARIAN' })).not.toBeChecked();
    expect(screen.getByRole('checkbox', { name: 'PEANUTS' })).toBeChecked();
    expect(screen.queryByRole('button', { name: 'Remove VEGAN' })).not.toBeInTheDocument();
  });

  test('an unsaved change says to save, and saving reloads the list from the server', async () => {
    getCurrentUser.mockResolvedValue(customer('PEANUTS'));
    getFoodsWithinCalorieBudget.mockResolvedValueOnce(
      recommendation([food(1, 'GARDEN SALAD'), food(2, 'CHEESE PIZZA', ['MILK'])], 2),
    );

    renderPage();
    await screen.findByText('CHEESE PIZZA');

    await userEvent.click(screen.getByRole('checkbox', { name: 'VEGAN' }));

    // still the old list: the server has not been told yet
    expect(screen.getByText('CHEESE PIZZA')).toBeInTheDocument();
    expect(screen.getByText(/Save your allergies to update this list/)).toBeInTheDocument();

    getCurrentUser.mockResolvedValue(customer('PEANUTS, VEGAN'));
    getFoodsWithinCalorieBudget.mockResolvedValueOnce(
      recommendation([food(1, 'GARDEN SALAD')], 19),
    );
    await userEvent.click(screen.getByRole('button', { name: 'Save Allergies' }));

    expect(updateUserPreferences).toHaveBeenCalledWith('no-limit', 'PEANUTS, VEGAN', 2000);
    await waitFor(() => expect(screen.queryByText('CHEESE PIZZA')).not.toBeInTheDocument());
    expect(getFoodsWithinCalorieBudget).toHaveBeenCalledTimes(2);
    expect(screen.getByText(/19 menu item\(s\) are excluded/)).toBeInTheDocument();
    expect(screen.queryByText(/Save your allergies to update this list/)).not.toBeInTheDocument();
  });
});
