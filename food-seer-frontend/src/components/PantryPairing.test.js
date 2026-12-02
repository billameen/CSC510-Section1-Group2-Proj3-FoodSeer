import React from 'react';
import { render, screen } from '@testing-library/react';
import '@testing-library/jest-dom';
import PantryPairing from './PantryPairing';
import { checkRecipeSafety } from '../services/api';

jest.mock('../services/api', () => ({
  checkRecipeSafety: jest.fn(),
}));

const cartWith = (...names) =>
  Object.fromEntries(
    names.map((foodName, index) => [
      index + 1,
      { food: { id: index + 1, foodName, price: 10 }, quantity: 1 },
    ]),
  );

describe('PantryPairing', () => {
  beforeEach(() => {
    jest.clearAllMocks();
  });

  test('sends every recipe to the server once and hides the ones it says are unsafe', async () => {
    // a "lactose intolerant" customer: the server marks the yogurt dip (2) unsafe
    checkRecipeSafety.mockResolvedValue([2]);

    render(<PantryPairing cart={cartWith('CHICKEN WRAP')} />);

    expect(await screen.findByText('Creamy Honey Mustard')).toBeInTheDocument();
    expect(screen.queryByText('Garlic Yogurt Dip')).not.toBeInTheDocument();
    expect(checkRecipeSafety).toHaveBeenCalledTimes(1);
    const sent = checkRecipeSafety.mock.calls[0][0];
    expect(Object.keys(sent)).toHaveLength(16);
    expect(sent[2]).toEqual(['MILK', 'DAIRY', 'LACTOSE']);
  });

  test('shows no recipe until the server has answered', () => {
    checkRecipeSafety.mockReturnValue(new Promise(() => {}));

    render(<PantryPairing cart={cartWith('CHICKEN WRAP')} />);

    expect(screen.getByText('Checking pairings against your allergies...')).toBeInTheDocument();
    expect(screen.queryByText('Creamy Honey Mustard')).not.toBeInTheDocument();
    expect(screen.queryByText('Garlic Yogurt Dip')).not.toBeInTheDocument();
  });

  test('shows no recipe if the check fails', async () => {
    checkRecipeSafety.mockRejectedValue(new Error('Network down'));

    render(<PantryPairing cart={cartWith('CHICKEN WRAP')} />);

    expect(
      await screen.findByText(/couldn't check these pairings against your allergies/),
    ).toBeInTheDocument();
    expect(screen.queryByText('Creamy Honey Mustard')).not.toBeInTheDocument();
  });

  test('renders nothing and asks nothing when no cart item has pairings', () => {
    const { container } = render(<PantryPairing cart={cartWith('COFFEE')} />);

    expect(container).toBeEmptyDOMElement();
    expect(checkRecipeSafety).not.toHaveBeenCalled();
  });
});
