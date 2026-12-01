import React from 'react';
import { render, screen } from '@testing-library/react';
import '@testing-library/jest-dom';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import Quiz from './Quiz';
import { getCurrentUser, getAllFoods } from '../services/api';

jest.mock('../services/api', () => ({
  getCurrentUser: jest.fn(),
  getAllFoods: jest.fn(),
}));

const food = (id, foodName, price, allergies = [], amount = 5) => ({
  id, foodName, price, allergies, amount, rating: 0, numberOfRatings: 0,
});

// Every dish below is a good match for the answers in answerQuiz(), so only
// the customer's restrictions, budget and stock can keep one off the results.
const MENU = [
  food(1, 'PEANUT COOKIE', 3, ['PEANUT']),
  food(2, 'CHOCOLATE CAKE', 7, ['MILK']),
  food(3, 'FRUIT YOGURT', 4, []),
  food(4, 'GOLD LEAF CAKE', 30, []),
  food(5, 'ICE CREAM CAKE', 6, [], 0),
];

// /api/users/me returns the preferences at the top level, as saved by the
// Preferences page: a comma-separated string and a tier name.
const customer = (dietaryRestrictions, costPreference = 'no-limit') => ({
  id: 7, username: 'quizzer', role: 'ROLE_CUSTOMER', dietaryRestrictions, costPreference,
});

const renderPage = () => render(<MemoryRouter><Quiz /></MemoryRouter>);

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
    getAllFoods.mockResolvedValue(MENU);
  });

  test('a customer allergic to PEANUT is never shown a peanut dish', async () => {
    getCurrentUser.mockResolvedValue(customer('PEANUT'));

    renderPage();
    await answerQuiz();

    expect(screen.queryByText('PEANUT COOKIE')).not.toBeInTheDocument();
    expect(screen.getByText('FRUIT YOGURT')).toBeInTheDocument();
  });

  test('every saved restriction is applied, not just the first', async () => {
    getCurrentUser.mockResolvedValue(customer('PEANUT, MILK'));

    renderPage();
    await answerQuiz();

    expect(screen.queryByText('PEANUT COOKIE')).not.toBeInTheDocument();
    expect(screen.queryByText('CHOCOLATE CAKE')).not.toBeInTheDocument();
    expect(screen.getByText('FRUIT YOGURT')).toBeInTheDocument();
  });

  test('the budget tier and stock are applied', async () => {
    getCurrentUser.mockResolvedValue(customer('', 'budget'));

    renderPage();
    await answerQuiz();

    expect(screen.queryByText('GOLD LEAF CAKE')).not.toBeInTheDocument();
    expect(screen.queryByText('ICE CREAM CAKE')).not.toBeInTheDocument();
    expect(screen.getByText('PEANUT COOKIE')).toBeInTheDocument();
  });
});
