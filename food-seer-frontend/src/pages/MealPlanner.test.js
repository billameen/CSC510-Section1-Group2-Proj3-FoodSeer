import React from 'react';
import { act, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import '@testing-library/jest-dom';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import MealPlanner, { SWAP_FLASH_MS } from './MealPlanner';
import { todayIso } from '../components/meal-planner/planUtils';
import {
  generateMealPlan,
  getCurrentMealPlan,
  lockPlannedMeal,
  movePlannedMeal,
  orderPlannedDay,
  swapPlannedMeal,
  tweakMealPlan,
} from '../services/api';

jest.mock('../services/api', () => ({
  getCurrentMealPlan: jest.fn(),
  generateMealPlan: jest.fn(),
  swapPlannedMeal: jest.fn(),
  lockPlannedMeal: jest.fn(),
  movePlannedMeal: jest.fn(),
  orderPlannedMeal: jest.fn(),
  orderPlannedDay: jest.fn(),
  markPlannedMealEaten: jest.fn(),
  tweakMealPlan: jest.fn(),
}));

// Canvas charts don't render in jsdom; the stand-in shows what was plotted.
jest.mock('react-chartjs-2', () => {
  const mockReact = require('react');
  return {
    Chart: (props) =>
      mockReact.createElement('div', {
        'data-testid': 'calorie-chart',
        'data-planned': props.data.datasets[0].data.join(','),
        'data-target': props.data.datasets[1].data.join(','),
      }),
  };
});

const iso = (date) => todayIso(date);
const today = todayIso();
const monday = (() => {
  const d = new Date();
  d.setDate(d.getDate() - ((d.getDay() + 6) % 7));
  return d;
})();
const dates = Array.from({ length: 7 }, (_, i) => {
  const d = new Date(monday);
  d.setDate(monday.getDate() + i);
  return iso(d);
});

const dish = (foodId, foodName, calories, price, allergens = []) => ({
  foodId,
  foodName,
  calories,
  price,
  allergens,
});

const meal = (mealType, dishes, extra = {}) => ({
  mealType,
  skipped: false,
  locked: false,
  eaten: false,
  orderId: null,
  calories: dishes.reduce((s, d) => s + d.calories, 0),
  price: dishes.reduce((s, d) => s + d.price, 0),
  dishes,
  ...extra,
});

const STATUSES = ['GREEN', 'AMBER', 'RED', 'GREEN', 'GREEN', 'GREEN', 'GREEN'];
const CALORIES = [2000, 1700, 1200, 2000, 2000, 2000, 2000];

const makePlan = (overrides = {}) => ({
  id: 9,
  weekStart: dates[0],
  dailyCalorieTarget: 2000,
  weeklyPriceCap: 400,
  maxRepeats: 2,
  avoidFoodIds: [],
  preferFoodIds: [],
  skipMeals: [],
  summary: 'This week averages 1843 kcal a day against your 2000 kcal target.',
  weeklyCost: 315,
  warnings: [],
  days: dates.map((date, i) => ({
    date,
    calories: CALORIES[i],
    target: 2000,
    status: STATUSES[i],
    warnings:
      STATUSES[i] === 'GREEN' ? [] : [`${CALORIES[i]} kcal is below your 2000 kcal target.`],
    meals: [
      meal('BREAKFAST', [dish(3, 'BAGEL', 250, 4, ['GLUTEN', 'SESAME'])]),
      meal('LUNCH', [
        dish(10, 'GARDEN SALAD', 120, 10),
        dish(26, 'HUMMUS WRAP', 420, 9, ['WHEAT']),
      ]),
      meal('DINNER', [dish(19, 'STEAK', 679, 28, ['BEEF'])]),
    ],
  })),
  ...overrides,
});

// The same plan with one meal replaced.
const withMeal = (plan, date, mealType, replacement) => ({
  ...plan,
  days: plan.days.map((d) =>
    d.date !== date
      ? d
      : { ...d, meals: d.meals.map((m) => (m.mealType === mealType ? replacement : m)) },
  ),
});

const cell = (date, mealType) => screen.getByTestId(`meal-${date}|${mealType}`);

const renderPage = async () => {
  render(
    <MemoryRouter>
      <MealPlanner />
    </MemoryRouter>,
  );
  await waitFor(() => expect(screen.queryByText(/Loading your meal plan/)).not.toBeInTheDocument());
};

beforeEach(() => {
  jest.clearAllMocks();
});

test('renders the week as a 7 x 3 grid of dish cards', async () => {
  getCurrentMealPlan.mockResolvedValue(makePlan());
  await renderPage();

  const grid = screen.getByRole('table', { name: "This week's meals" });
  expect(within(grid).getAllByTestId(/^day-/)).toHaveLength(7);
  expect(within(grid).getAllByTestId(/^meal-/)).toHaveLength(21);

  const lunch = cell(dates[0], 'LUNCH');
  expect(within(lunch).getByText('Garden Salad')).toBeInTheDocument();
  expect(within(lunch).getByText('Hummus Wrap')).toBeInTheDocument();
  expect(within(lunch).getByText('420 kcal · $9')).toBeInTheDocument();
  expect(within(lunch).getByText('wheat')).toBeInTheDocument();
  expect(within(lunch).getByText('540 kcal · $19')).toBeInTheDocument();
  expect(screen.getByText(/of your \$400 cap/)).toBeInTheDocument();
  expect(screen.getByText('$315')).toBeInTheDocument();
  expect(screen.getByTestId('calorie-chart')).toHaveAttribute('data-planned', CALORIES.join(','));
  expect(screen.getByTestId('calorie-chart')).toHaveAttribute(
    'data-target',
    Array(7).fill(2000).join(','),
  );
});

test("colors each day's calorie bar green, amber or red", async () => {
  getCurrentMealPlan.mockResolvedValue(makePlan());
  await renderPage();

  const expected = {
    GREEN: 'rgb(10, 172, 35)',
    AMBER: 'rgb(251, 179, 21)',
    RED: 'rgb(220, 60, 61)',
  };
  dates.forEach((date, i) => {
    expect(screen.getByTestId(`day-${date}`)).toHaveAttribute('data-status', STATUSES[i]);
    const bar = screen.getByTestId(`bar-${date}`);
    expect(bar).toHaveClass(`mp-${STATUSES[i].toLowerCase()}`);
    expect(bar).toHaveStyle({ backgroundColor: expected[STATUSES[i]] });
  });
  expect(screen.getByRole('meter', { name: /1200 of 2000 kcal, off target/ })).toBeInTheDocument();
  expect(screen.getByText('1700 kcal is below your 2000 kcal target.')).toBeInTheDocument();
});

test('swap updates only the swapped cell and highlights it', async () => {
  jest.useFakeTimers();
  try {
    const plan = makePlan();
    getCurrentMealPlan.mockResolvedValue(plan);
    swapPlannedMeal.mockResolvedValue(
      withMeal(plan, today, 'LUNCH', meal('LUNCH', [dish(24, 'TOFU BOWL', 380, 12, ['SOY'])])),
    );
    await renderPage();

    const before = cell(today, 'DINNER').textContent;
    fireEvent.click(within(cell(today, 'LUNCH')).getByRole('button', { name: 'Swap' }));

    await waitFor(() =>
      expect(within(cell(today, 'LUNCH')).getByText('Tofu Bowl')).toBeInTheDocument(),
    );
    expect(swapPlannedMeal).toHaveBeenCalledWith(9, today, 'LUNCH');
    expect(within(cell(today, 'LUNCH')).queryByText('Garden Salad')).not.toBeInTheDocument();
    expect(cell(today, 'DINNER').textContent).toBe(before);
    const otherDay = dates.find((d) => d !== today);
    expect(within(cell(otherDay, 'LUNCH')).getByText('Garden Salad')).toBeInTheDocument();
    expect(cell(today, 'LUNCH')).toHaveClass('mp-meal--swapped');

    act(() => jest.advanceTimersByTime(SWAP_FLASH_MS));
    expect(cell(today, 'LUNCH')).not.toHaveClass('mp-meal--swapped');
  } finally {
    jest.useRealTimers();
  }
});

test('a server refusal is shown and the grid stays as it was', async () => {
  getCurrentMealPlan.mockResolvedValue(makePlan());
  const refused = new Error('Nothing else on the menu fits this meal.');
  refused.status = 409;
  swapPlannedMeal.mockRejectedValue(refused);
  await renderPage();

  userEvent.click(within(cell(today, 'LUNCH')).getByRole('button', { name: 'Swap' }));

  expect(await screen.findByRole('alert')).toHaveTextContent(
    'Nothing else on the menu fits this meal.',
  );
  expect(within(cell(today, 'LUNCH')).getByText('Garden Salad')).toBeInTheDocument();
});

test('locking pins a meal and hides its swap button', async () => {
  const plan = makePlan();
  getCurrentMealPlan.mockResolvedValue(plan);
  const locked = { ...plan.days.find((d) => d.date === today).meals[1], locked: true };
  lockPlannedMeal.mockResolvedValue(withMeal(plan, today, 'LUNCH', locked));
  await renderPage();

  userEvent.click(within(cell(today, 'LUNCH')).getByRole('button', { name: /^Lock / }));

  await waitFor(() => expect(cell(today, 'LUNCH')).toHaveClass('mp-meal--locked'));
  expect(lockPlannedMeal).toHaveBeenCalledWith(9, today, 'LUNCH', true);
  expect(within(cell(today, 'LUNCH')).getByRole('button', { name: /^Unlock / })).toHaveAttribute(
    'aria-pressed',
    'true',
  );
  expect(
    within(cell(today, 'LUNCH')).queryByRole('button', { name: 'Swap' }),
  ).not.toBeInTheDocument();
});

test('dragging a meal onto another slot asks the server to move it', async () => {
  const plan = makePlan();
  getCurrentMealPlan.mockResolvedValue(plan);
  movePlannedMeal.mockResolvedValue(plan);
  await renderPage();

  const dataTransfer = { setData: jest.fn(), effectAllowed: '' };
  fireEvent.dragStart(cell(today, 'LUNCH'), { dataTransfer });
  fireEvent.dragOver(cell(today, 'DINNER'), { dataTransfer });
  fireEvent.drop(cell(today, 'DINNER'), { dataTransfer });

  await waitFor(() =>
    expect(movePlannedMeal).toHaveBeenCalledWith(9, today, 'LUNCH', today, 'DINNER'),
  );
  expect(cell(today, 'LUNCH')).toHaveAttribute('draggable', 'true');
});

test("ordering today's meals sends one order for the day", async () => {
  const plan = makePlan();
  getCurrentMealPlan.mockResolvedValue(plan);
  orderPlannedDay.mockResolvedValue(plan);
  await renderPage();

  userEvent.click(
    within(screen.getByTestId(`day-${today}`)).getByRole('button', { name: "Order today's meals" }),
  );

  await waitFor(() => expect(orderPlannedDay).toHaveBeenCalledWith(9, today));
  expect(await screen.findByRole('status')).toHaveTextContent('as one order');
});

test('earlier days and ordered meals cannot be swapped or ordered again', async () => {
  const plan = makePlan();
  const ordered = { ...plan.days.find((d) => d.date === today).meals[2], orderId: 55 };
  getCurrentMealPlan.mockResolvedValue(withMeal(plan, today, 'DINNER', ordered));
  await renderPage();

  const dinner = cell(today, 'DINNER');
  expect(within(dinner).getByText('Ordered #55')).toBeInTheDocument();
  expect(within(dinner).queryByRole('button', { name: 'Swap' })).not.toBeInTheDocument();
  expect(within(dinner).queryByRole('button', { name: 'Order this meal' })).not.toBeInTheDocument();
  expect(within(dinner).getByRole('button', { name: 'Mark eaten' })).toBeInTheDocument();
  if (dates[0] !== today) {
    expect(
      within(cell(dates[0], 'LUNCH')).queryByRole('button', { name: 'Swap' }),
    ).not.toBeInTheDocument();
    expect(cell(dates[0], 'LUNCH')).toHaveAttribute('draggable', 'false');
  }
});

test('without a plan the page offers to plan the week', async () => {
  const missing = new Error('No plan for this week yet.');
  missing.status = 404;
  getCurrentMealPlan.mockRejectedValue(missing);
  generateMealPlan.mockResolvedValue(makePlan());
  await renderPage();

  expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  userEvent.type(screen.getByLabelText('Daily calories'), '1800');
  userEvent.click(screen.getByLabelText('Breakfast'));
  userEvent.click(screen.getByRole('button', { name: 'Plan my week' }));

  await waitFor(() =>
    expect(generateMealPlan).toHaveBeenCalledWith({
      dailyCalorieTarget: 1800,
      skipMeals: ['BREAKFAST'],
    }),
  );
  expect(await screen.findByRole('table', { name: "This week's meals" })).toBeInTheDocument();
});

test('the assistant shows what changed, and an offline model leaves the plan alone', async () => {
  const plan = makePlan();
  getCurrentMealPlan.mockResolvedValue(plan);
  tweakMealPlan.mockResolvedValueOnce({
    plan: { ...plan, weeklyPriceCap: 300, summary: 'A cheaper week.' },
    applied: ['Set the weekly price cap to $300.'],
    ignored: ['Ignored the unknown setting "allergies".'],
    summaryByAssistant: true,
  });
  await renderPage();

  userEvent.type(screen.getByLabelText('Ask the assistant to adjust your week'), 'cheaper please');
  userEvent.click(screen.getByRole('button', { name: 'Adjust' }));

  expect(await screen.findByText('✓ Set the weekly price cap to $300.')).toBeInTheDocument();
  expect(screen.getByText('Ignored the unknown setting "allergies".')).toBeInTheDocument();
  expect(screen.getByText('A cheaper week.')).toBeInTheDocument();
  expect(tweakMealPlan).toHaveBeenCalledWith(9, 'cheaper please');

  const offline = new Error('down');
  offline.status = 503;
  tweakMealPlan.mockRejectedValueOnce(offline);
  userEvent.type(screen.getByLabelText('Ask the assistant to adjust your week'), 'no fish');
  userEvent.click(screen.getByRole('button', { name: 'Adjust' }));

  expect(await screen.findByRole('alert')).toHaveTextContent('The assistant is offline right now');
  expect(screen.getByText('A cheaper week.')).toBeInTheDocument();
});
