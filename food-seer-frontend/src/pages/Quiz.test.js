import React from 'react';
import { render, screen } from '@testing-library/react';
import '@testing-library/jest-dom';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import Quiz from './Quiz';
import { getCurrentUser, getSafeFoods, getAllFoods } from '../services/api';

jest.mock('../services/api', () => ({
  getCurrentUser: jest.fn(),
  getSafeFoods: jest.fn(),
  getAllFoods: jest.fn(),
}));

const food = (id, foodName, price, allergies = [], amount = 5) => ({
  id,
  foodName,
  price,
  allergies,
  amount,
  rating: 0,
  numberOfRatings: 0,
});

const FRUIT_YOGURT = food(3, 'FRUIT YOGURT', 4);
const CHOCOLATE_CAKE = food(2, 'CHOCOLATE CAKE', 7, ['MILK']);
const PEANUT_COOKIE = food(1, 'PEANUT COOKIE', 3, ['PEANUTS']);

// What GET /api/foods/safe returns: the dishes the server kept, and how many
// it hid for each reason.
const safeMenu = (foods, extra = {}) => ({
  foods,
  menuSize: 31,
  hiddenForAllergens: 0,
  hiddenOutOfStock: 0,
  hiddenOverBudget: 0,
  costPreference: 'no-limit',
  dietaryRestrictions: null,
  ...extra,
});

const CUSTOMER = { id: 7, username: 'quizzer', role: 'ROLE_CUSTOMER' };

const renderPage = () =>
  render(
    <MemoryRouter>
      <Quiz />
    </MemoryRouter>,
  );

// Every dish above is a good match for these answers, so the quiz would rank
// any of them in the top five if it were sent.
const answerQuiz = async () => {
  // Wait until the menu has loaded, or the quiz would score an empty list.
  await screen.findByText(/Available options/);
  await userEvent.click(screen.getByRole('button', { name: /Sweet\/Dessert/ }));
  await userEvent.click(screen.getByRole('button', { name: 'Light/Small' }));
  await userEvent.click(screen.getByRole('button', { name: /Hot/ }));
  await userEvent.click(screen.getByRole('button', { name: /Breakfast/ }));
  await userEvent.click(screen.getByRole('button', { name: 'Sweet' }));
  await screen.findByText(/Your Personalized Recommendations/);
};

describe('Quiz', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    localStorage.clear();
    getCurrentUser.mockResolvedValue(CUSTOMER);
  });

  test('ranks only the dishes the server says are safe, and never reads the whole menu', async () => {
    // the server hid PEANUT COOKIE and CHOCOLATE CAKE for "peanuts, milk"
    getSafeFoods.mockResolvedValue(
      safeMenu([FRUIT_YOGURT], {
        dietaryRestrictions: 'peanuts, milk',
        hiddenForAllergens: 2,
      }),
    );

    renderPage();
    await answerQuiz();

    expect(screen.getByText('FRUIT YOGURT')).toBeInTheDocument();
    expect(screen.queryByText('PEANUT COOKIE')).not.toBeInTheDocument();
    expect(screen.getByText(/All recommendations exclude peanuts, milk/)).toBeInTheDocument();
    expect(getAllFoods).not.toHaveBeenCalled();
  });

  test('has no allergy check of its own: what the server sends is what is ranked', async () => {
    // The server never sends a MILK dish to a MILK customer. Sending one here
    // shows the page does not filter again, so it cannot disagree with the
    // server about what is safe.
    getSafeFoods.mockResolvedValue(
      safeMenu([CHOCOLATE_CAKE, FRUIT_YOGURT], { dietaryRestrictions: 'MILK' }),
    );

    renderPage();
    await answerQuiz();

    expect(screen.getByText('CHOCOLATE CAKE')).toBeInTheDocument();
  });

  test('shows the saved budget tier and how many dishes the allergies hid', async () => {
    getSafeFoods.mockResolvedValue(
      safeMenu([FRUIT_YOGURT], {
        costPreference: 'premium',
        dietaryRestrictions: 'peanuts, vegan',
        hiddenForAllergens: 18,
      }),
    );

    renderPage();

    expect(await screen.findByText(/Premium \(any price\)/)).toBeInTheDocument();
    expect(screen.getByText(/peanuts, vegan \(18 dishes hidden\)/)).toBeInTheDocument();
  });

  test('results saved before an allergy was added keep only dishes the server still lists', async () => {
    // finished the quiz last week, before saving PEANUTS
    localStorage.setItem(
      `quizState_${CUSTOMER.id}`,
      JSON.stringify({
        currentQuestion: 4,
        answers: {},
        isComplete: true,
        recommendations: [PEANUT_COOKIE, { ...FRUIT_YOGURT, price: 99 }],
      }),
    );
    getSafeFoods.mockResolvedValue(safeMenu([FRUIT_YOGURT], { dietaryRestrictions: 'PEANUTS' }));

    renderPage();

    expect(await screen.findByText('FRUIT YOGURT')).toBeInTheDocument();
    expect(screen.queryByText('PEANUT COOKIE')).not.toBeInTheDocument();
    expect(screen.getByText('$4.00')).toBeInTheDocument();
  });
});
