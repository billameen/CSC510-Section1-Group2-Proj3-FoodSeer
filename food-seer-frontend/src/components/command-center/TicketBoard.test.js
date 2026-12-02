import React from 'react';
import { act, render, screen } from '@testing-library/react';
import '@testing-library/jest-dom';
import TicketBoard from './TicketBoard';
import { boardReducer, initialBoard } from '../../data/ticketBoard';

const boardWith = (tickets) =>
  boardReducer(initialBoard, { type: 'loaded', board: { tickets }, at: Date.now() });

const ticket = (id, ageSeconds, extra = {}) => ({
  id,
  status: 'Placed',
  ageSeconds,
  items: [{ name: 'PAD THAI', quantity: 2 }],
  driverUsername: null,
  allergy: false,
  ...extra,
});

describe('TicketBoard', () => {
  beforeEach(() => {
    jest.useFakeTimers();
    jest.setSystemTime(new Date('2026-11-30T12:00:00'));
  });

  afterEach(() => {
    jest.useRealTimers();
  });

  test('a ticket turns amber at the amber minute and red at the red minute', () => {
    // 9:58 old, amber at 10 min, red at 20 min.
    render(
      <TicketBoard board={boardWith([ticket(1, 598)])} cap={8} amberMinutes={10} redMinutes={20} />,
    );
    const level = () => screen.getByTestId('ticket-1').getAttribute('data-level');

    expect(level()).toBe('ok');
    expect(screen.getByTestId('ticket-1')).toHaveTextContent('9:58');

    act(() => jest.advanceTimersByTime(1000)); // 9:59
    expect(level()).toBe('ok');

    act(() => jest.advanceTimersByTime(1000)); // 10:00
    expect(level()).toBe('amber');
    expect(screen.getByTestId('ticket-1')).toHaveClass('level-amber');
    expect(screen.getByTestId('ticket-1')).toHaveTextContent('Running long');

    act(() => jest.advanceTimersByTime(599 * 1000)); // 19:59
    expect(level()).toBe('amber');

    act(() => jest.advanceTimersByTime(1000)); // 20:00
    expect(level()).toBe('red');
    expect(screen.getByTestId('ticket-1')).toHaveClass('level-red');
    expect(screen.getByTestId('ticket-1')).toHaveTextContent('Late');
  });

  test('shows items, allergy hand-off and driver', () => {
    render(
      <TicketBoard
        board={boardWith([
          ticket(2, 30, {
            status: 'Claimed',
            driverUsername: 'demo_driver1',
            allergy: true,
            allergyRestrictions: 'PEANUTS',
            staffAcknowledged: true,
          }),
        ])}
        cap={8}
        amberMinutes={10}
        redMinutes={20}
      />,
    );
    const t = screen.getByTestId('ticket-2');
    expect(t).toHaveTextContent('2× PAD THAI');
    expect(t).toHaveTextContent('⚠️ PEANUTS');
    expect(t).toHaveTextContent('Staff ✓ · Driver ✗');
    expect(t).toHaveTextContent('demo_driver1');
    expect(screen.getByTestId('column-Claimed')).toContainElement(t);
  });

  test('caps each column and counts the rest', () => {
    const many = Array.from({ length: 5 }, (_, i) => ticket(i + 1, 100 - i));
    render(<TicketBoard board={boardWith(many)} cap={3} amberMinutes={10} redMinutes={20} />);
    expect(screen.getAllByTestId(/ticket-/)).toHaveLength(3);
    expect(screen.getByText('+2 more')).toBeInTheDocument();
    // Oldest first: tickets 1, 2, 3 are the oldest.
    expect(screen.getAllByTestId(/ticket-/).map((el) => el.dataset.testid)).toEqual([
      'ticket-1',
      'ticket-2',
      'ticket-3',
    ]);
  });
});
