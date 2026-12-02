import React from 'react';
import { render, screen } from '@testing-library/react';
import '@testing-library/jest-dom';
import { MemoryRouter } from 'react-router-dom';
import Recommendations from './Recommendations';
import { getCurrentUser, getSafeFoods, getAllFoods } from '../services/api';

jest.mock('../services/api', () => ({
  getCurrentUser: jest.fn(),
  logout: jest.fn(),
  getSafeFoods: jest.fn(),
  getAllFoods: jest.fn(),
}));

const food = (id, foodName, price, allergies = []) => ({
  id,
  foodName,
  price,
  allergies,
  amount: 5,
  rating: 0,
  numberOfRatings: 0,
});

const customer = (dietaryRestrictions, costPreference) => ({
  id: 7,
  username: 'sam',
  role: 'ROLE_CUSTOMER',
  dietaryRestrictions,
  costPreference,
});

const safeMenu = (foods, hidden = {}) => ({
  foods,
  menuSize: 31,
  hiddenForAllergens: 0,
  hiddenOutOfStock: 0,
  hiddenOverBudget: 0,
  costPreference: 'budget',
  dietaryRestrictions: 'peanuts, vegan',
  ...hidden,
});

const renderPage = () =>
  render(
    <MemoryRouter>
      <Recommendations />
    </MemoryRouter>,
  );

describe('Recommendations', () => {
  beforeEach(() => {
    jest.clearAllMocks();
  });

  test('shows the safe menu from the server and why the other dishes are hidden', async () => {
    getCurrentUser.mockResolvedValue(customer('peanuts, vegan', 'budget'));
    getSafeFoods.mockResolvedValue(
      safeMenu([food(1, 'COFFEE', 3), food(2, 'BAGEL', 4, ['GLUTEN'])], {
        hiddenForAllergens: 18,
        hiddenOutOfStock: 1,
        hiddenOverBudget: 10,
      }),
    );

    renderPage();

    expect(await screen.findByText('COFFEE')).toBeInTheDocument();
    expect(screen.getByText('BAGEL')).toBeInTheDocument();
    expect(screen.getByText('Showing 2 of 31 dishes on the menu.')).toBeInTheDocument();
    expect(
      screen.getByText(
        'Hidden: 18 for your allergies or diet, 1 out of stock, 10 over your budget.',
      ),
    ).toBeInTheDocument();
    expect(getAllFoods).not.toHaveBeenCalled();
  });

  test('has no allergy check of its own: a dish the server sends is shown', async () => {
    // The server never sends a MILK dish to a MILK customer; sending one here
    // shows the page does not filter again with a rule of its own.
    getCurrentUser.mockResolvedValue(customer('MILK', null));
    getSafeFoods.mockResolvedValue(safeMenu([food(1, 'ICE CREAM', 6, ['MILK'])]));

    renderPage();

    expect(await screen.findByText('ICE CREAM')).toBeInTheDocument();
  });

  test('names only the reasons that hid something, and says when nothing is left', async () => {
    getCurrentUser.mockResolvedValue(customer('peanuts, vegan', 'budget'));
    getSafeFoods.mockResolvedValue(safeMenu([], { hiddenForAllergens: 31 }));

    renderPage();

    expect(await screen.findByText('No foods match your current preferences.')).toBeInTheDocument();
    expect(screen.getByText('Hidden: 31 for your allergies or diet.')).toBeInTheDocument();
  });

  test('says nothing about hidden dishes when none were hidden', async () => {
    getCurrentUser.mockResolvedValue(customer(null, null));
    getSafeFoods.mockResolvedValue(safeMenu([food(1, 'COFFEE', 3)]));

    renderPage();

    expect(await screen.findByText('COFFEE')).toBeInTheDocument();
    expect(screen.queryByText(/^Hidden:/)).not.toBeInTheDocument();
  });
});
