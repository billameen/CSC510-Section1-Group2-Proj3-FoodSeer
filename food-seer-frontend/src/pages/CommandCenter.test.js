import React from 'react';
import { act, render, screen, waitFor, within } from '@testing-library/react';
import '@testing-library/jest-dom';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import CommandCenter, { SUMMARY_REFRESH_MS } from './CommandCenter';
import { LiveUpdatesProvider } from '../live/LiveUpdates';
import { getOpsBoard, getOpsSummary } from '../services/api';

jest.mock('../services/api', () => ({
  API_BASE_URL: 'http://api',
  isAuthenticated: () => true,
  getStreamTicket: jest.fn(),
  getOpsSummary: jest.fn(),
  getOpsBoard: jest.fn(),
}));

// Canvas charts don't render in jsdom; stand-ins show which chart is where.
jest.mock('react-chartjs-2', () => {
  const mockReact = require('react');
  const chart = (kind) => (props) =>
    mockReact.createElement('div', {
      'data-testid': `chart-${kind}`,
      'data-label': props.data.datasets[0].label,
    });
  return { Line: chart('line'), Bar: chart('bar') };
});

const days = [
  '2026-11-24',
  '2026-11-25',
  '2026-11-26',
  '2026-11-27',
  '2026-11-28',
  '2026-11-29',
  '2026-11-30',
];

const summary = (overrides = {}) => ({
  window: 'today',
  config: {
    targetMinutes: 45,
    lowStockThreshold: 10,
    ticketAmberMinutes: 10,
    ticketRedMinutes: 20,
    boardColumnCap: 8,
  },
  totals: {
    orders: 214,
    delivered: 190,
    cancelled: 12,
    open: 12,
    onTime: 171,
    onTimePercent: 90,
    cancelRate: 5.6,
    revenue: 3120.5,
    avgDeliverySeconds: 2040,
  },
  statusCounts: {},
  stages: [
    { stage: 'claim', label: 'Placed → Claimed', count: 200, avgSeconds: 240, p90Seconds: 400 },
    {
      stage: 'pickup',
      label: 'Claimed → Picked Up',
      count: 195,
      avgSeconds: 800,
      p90Seconds: 1000,
    },
    {
      stage: 'delivery',
      label: 'Picked Up → Delivered',
      count: 190,
      avgSeconds: 1000,
      p90Seconds: 1500,
    },
    { stage: 'total', label: 'Placed → Delivered', count: 190, avgSeconds: 2040, p90Seconds: 2700 },
  ],
  ordersPerHour: { today: Array(24).fill(3), yesterday: Array(24).fill(4) },
  daily: days.map((date, i) => ({
    date,
    orders: 200 + i,
    avgDeliverySeconds: 2000,
    onTimePercent: 90,
    revenue: 3000,
    cancelRate: 6,
  })),
  topDishes: [{ foodId: 1, name: 'COFFEE', quantity: 40, revenue: 120 }],
  lowStock: [{ foodId: 5, name: 'YOGURT', amount: 4, threshold: 10 }],
  openIncidents: [
    {
      id: 3,
      allergen: 'PEANUTS',
      status: 'PENDING_REVIEW',
      source: 'CUSTOMER',
      exposedOrderCount: 2,
    },
  ],
  ...overrides,
});

const ticket = (id, status, ageSeconds = 60) => ({
  id,
  status,
  ageSeconds,
  placedAt: '2026-11-30T12:00:00',
  items: [{ name: 'SOUP', quantity: 1 }],
  driverUsername: status === 'Placed' ? null : 'demo_driver1',
  allergy: false,
  allergyRestrictions: null,
  staffAcknowledged: false,
  driverAcknowledged: false,
});

const board = (...tickets) => ({ generatedAt: '2026-11-30T12:00:00', counts: {}, tickets });

let live;
const createConnection = (options) => {
  live = options;
  return { start: () => options.onStatus('live'), stop: () => {} };
};

// Renders the page and lets its first summary and board reads land.
const renderPage = async () => {
  render(
    <MemoryRouter initialEntries={['/command-center']}>
      <LiveUpdatesProvider createConnection={createConnection}>
        <Routes>
          <Route path="/command-center" element={<CommandCenter />} />
          <Route path="/allergy-incidents" element={<h1>Allergy Incidents page</h1>} />
        </Routes>
      </LiveUpdatesProvider>
    </MemoryRouter>,
  );
  await act(async () => {});
};

const push = (type, data, id = Math.floor(Math.random() * 1e6)) =>
  act(() => live.onEvent({ type, id, data }));

const column = (name) => screen.getByTestId(`column-${name}`);

describe('CommandCenter', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    getOpsSummary.mockResolvedValue(summary());
    getOpsBoard.mockResolvedValue(board(ticket(1, 'Placed'), ticket(2, 'Picked Up')));
  });

  afterEach(() => {
    jest.useRealTimers();
    document.body.classList.remove('cc-kiosk');
  });

  test('shows KPIs, sparklines, charts, the board, low stock and incidents on first load', async () => {
    await renderPage();

    expect(await screen.findByText('214')).toBeInTheDocument();
    expect(screen.getByRole('group', { name: 'Avg delivery' })).toHaveTextContent('34 min');
    expect(screen.getByRole('group', { name: 'On time' })).toHaveTextContent('90%');
    expect(screen.getByRole('group', { name: 'Revenue today' })).toHaveTextContent('$3,121');
    expect(screen.getByRole('group', { name: 'Cancel rate' })).toHaveTextContent('5.6%');
    // 5 sparklines + orders per hour; stage times + top dishes.
    expect(screen.getAllByTestId('chart-line')).toHaveLength(6);
    expect(screen.getAllByTestId('chart-bar').map((el) => el.dataset.label)).toEqual([
      'Average',
      'Units ordered',
    ]);

    expect(within(column('Placed')).getByTestId('ticket-1')).toBeInTheDocument();
    expect(within(column('Picked Up')).getByTestId('ticket-2')).toBeInTheDocument();
    expect(screen.getByTestId('stock-5')).toHaveTextContent('YOGURT');
    expect(screen.getByTestId('incident-3')).toHaveTextContent('PEANUTS');
    expect(screen.getByRole('status')).toHaveTextContent('Live');
  });

  test("a driver's claim moves the ticket to Claimed without a refetch", async () => {
    await renderPage();
    await screen.findByTestId('ticket-1');

    push('order.event', {
      orderId: 1,
      event: 'CLAIMED',
      status: 'Claimed',
      driverUsername: 'demo_driver2',
    });

    expect(within(column('Claimed')).getByTestId('ticket-1')).toHaveTextContent('demo_driver2');
    expect(within(column('Placed')).queryByTestId('ticket-1')).not.toBeInTheDocument();
    expect(getOpsBoard).toHaveBeenCalledTimes(1);
  });

  test('a new order is read from the server and appears in Placed', async () => {
    await renderPage();
    await screen.findByTestId('ticket-1');
    getOpsBoard.mockResolvedValue(
      board(ticket(1, 'Placed'), ticket(2, 'Picked Up'), ticket(9, 'Placed', 1)),
    );

    push('order.event', { orderId: 9, event: 'PLACED', status: 'Placed' });

    expect(await within(column('Placed')).findByTestId('ticket-9')).toBeInTheDocument();
    expect(getOpsBoard).toHaveBeenCalledTimes(2);
  });

  test('a delivered ticket animates off, then leaves the board', async () => {
    jest.useFakeTimers();
    await renderPage();

    push('order.event', { orderId: 2, event: 'DELIVERED', status: 'Delivered' });
    expect(screen.getByTestId('ticket-2')).toHaveClass('leaving');
    expect(screen.getByTestId('ticket-2')).toHaveTextContent('Delivered');

    act(() => jest.advanceTimersByTime(600));
    expect(screen.queryByTestId('ticket-2')).not.toBeInTheDocument();
  });

  test('more tickets than the cap show "+N more"', async () => {
    getOpsSummary.mockResolvedValue(
      summary({ config: { ...summary().config, boardColumnCap: 2 } }),
    );
    getOpsBoard.mockResolvedValue(
      board(
        ticket(1, 'Placed', 50),
        ticket(2, 'Placed', 40),
        ticket(3, 'Placed', 30),
        ticket(4, 'Placed', 20),
      ),
    );
    await renderPage();

    expect(await within(column('Placed')).findByText('+2 more')).toBeInTheDocument();
    expect(within(column('Placed')).getAllByTestId(/ticket-/)).toHaveLength(2);
  });

  test('stock.low adds the food and flashes it', async () => {
    jest.useFakeTimers();
    await renderPage();

    push('stock.low', { foodId: 8, foodName: 'TURKEY SANDWICH', amount: 9, threshold: 10 });
    expect(screen.getByTestId('stock-8')).toHaveClass('flash');
    expect(screen.getByTestId('stock-8')).toHaveTextContent('9 left');

    act(() => jest.advanceTimersByTime(3000));
    expect(screen.getByTestId('stock-8')).not.toHaveClass('flash');
  });

  test('a reported incident slides into the ticker, and clicking it opens Allergy Incidents', async () => {
    await renderPage();
    await screen.findByTestId('incident-3');

    push('incident.reported', {
      incidentId: 11,
      allergen: 'SESAME',
      status: 'PENDING_REVIEW',
      exposedOrderCount: 4,
    });
    const item = screen.getByTestId('incident-11');
    expect(item).toHaveTextContent('SESAME');
    expect(item.closest('li')).toHaveClass('new');

    await userEvent.click(item);
    expect(await screen.findByText('Allergy Incidents page')).toBeInTheDocument();
  });

  test('the summary is re-read every 30 s and when the stream recovers', async () => {
    jest.useFakeTimers();
    await renderPage();
    expect(getOpsSummary).toHaveBeenCalledTimes(1);

    await act(async () => {
      jest.advanceTimersByTime(SUMMARY_REFRESH_MS);
    });
    expect(getOpsSummary).toHaveBeenCalledTimes(2);

    await act(async () => {
      live.onEvent({ type: 'resync' });
    });
    expect(getOpsSummary).toHaveBeenCalledTimes(3);
    expect(getOpsBoard).toHaveBeenCalledTimes(2);
  });

  test('switching the window re-reads the summary for it', async () => {
    await renderPage();
    await screen.findByText('214');

    await userEvent.click(screen.getByRole('button', { name: '7 days' }));
    await waitFor(() => expect(getOpsSummary).toHaveBeenLastCalledWith('7d'));
    expect(screen.getByRole('group', { name: 'Orders · 7 days' })).toBeInTheDocument();
  });

  test('kiosk mode hides the nav (body class) and goes full screen', async () => {
    document.documentElement.requestFullscreen = jest.fn().mockResolvedValue();
    await renderPage();
    await screen.findByText('214');

    await userEvent.click(screen.getByRole('button', { name: /Kiosk mode/ }));
    expect(document.body).toHaveClass('cc-kiosk');
    expect(document.documentElement.requestFullscreen).toHaveBeenCalled();

    await userEvent.click(screen.getByRole('button', { name: /Exit kiosk/ }));
    expect(document.body).not.toHaveClass('cc-kiosk');
  });

  test('sound stays off until the user enables it', async () => {
    const play = jest.fn();
    const osc = {
      connect: () => ({ connect: () => {} }),
      start: play,
      stop: () => {},
      frequency: {},
      type: '',
    };
    window.AudioContext = jest.fn(() => ({
      currentTime: 0,
      destination: {},
      createOscillator: () => osc,
      createGain: () => ({
        gain: { setValueAtTime: () => {}, exponentialRampToValueAtTime: () => {} },
        connect: () => {},
      }),
      close: () => {},
    }));
    await renderPage();
    await screen.findByText('214');

    push('order.event', { orderId: 20, event: 'PLACED', status: 'Placed' });
    expect(window.AudioContext).not.toHaveBeenCalled();

    await userEvent.click(screen.getByRole('button', { name: /Enable sound/ }));
    expect(window.AudioContext).toHaveBeenCalledTimes(1);
    const before = play.mock.calls.length;
    push('order.event', { orderId: 21, event: 'PLACED', status: 'Placed' });
    expect(play.mock.calls.length).toBeGreaterThan(before);
    delete window.AudioContext;
  });
});
