import { boardReducer, columnsOf, initialBoard, needsRefetch, ticketAgeMs } from './ticketBoard';

const ticket = (id, status, ageSeconds, extra = {}) => ({
  id,
  status,
  ageSeconds,
  items: [{ name: 'SOUP', quantity: 1 }],
  driverUsername: null,
  allergy: false,
  ...extra,
});

const load = (tickets, state = initialBoard, at = 1000) =>
  boardReducer(state, { type: 'loaded', board: { tickets }, at });

describe('boardReducer', () => {
  test('a claim moves a known ticket and records the driver', () => {
    let s = load([ticket(1, 'Placed', 60)]);
    s = boardReducer(s, {
      type: 'event',
      data: { orderId: 1, event: 'CLAIMED', driverUsername: 'd1' },
    });
    expect(s.tickets[1].status).toBe('Claimed');
    expect(s.tickets[1].driverUsername).toBe('d1');
    expect(s.tickets[1].moves).toBe(1);
  });

  test('delivered and cancelled tickets leave, then are removed', () => {
    let s = load([ticket(1, 'Picked Up', 60), ticket(2, 'Placed', 30)]);
    s = boardReducer(s, { type: 'event', data: { orderId: 1, event: 'DELIVERED' } });
    s = boardReducer(s, { type: 'event', data: { orderId: 2, event: 'CANCELLED' } });
    expect(s.tickets[1].leaving).toBe('delivered');
    expect(s.tickets[2].leaving).toBe('cancelled');
    // A refetch that no longer lists them keeps them until the timer removes them.
    s = load([], s);
    expect(s.tickets[1]).toBeDefined();
    s = boardReducer(s, { type: 'remove', id: 1 });
    expect(s.tickets[1]).toBeUndefined();
  });

  test('a refetch with the same status does not replay the animation', () => {
    let s = load([ticket(1, 'Placed', 60)]);
    s = load([ticket(1, 'Placed', 90)], s);
    expect(s.tickets[1].moves).toBe(0);
    s = load([ticket(1, 'Claimed', 120)], s);
    expect(s.tickets[1].moves).toBe(1);
  });

  test('events for unknown orders change nothing', () => {
    const s = load([]);
    expect(boardReducer(s, { type: 'event', data: { orderId: 9, event: 'CLAIMED' } })).toBe(s);
  });
});

describe('needsRefetch', () => {
  const s = load([ticket(1, 'Placed', 60)]);
  test('new orders and hand-offs need the server, moves do not', () => {
    expect(needsRefetch(s, { orderId: 2, event: 'PLACED' })).toBe(true);
    expect(needsRefetch(s, { orderId: 1, event: 'ALLERGY_ACKNOWLEDGED' })).toBe(true);
    expect(needsRefetch(s, { orderId: 1, event: 'CLAIMED' })).toBe(false);
    expect(needsRefetch(s, { orderId: 3, event: 'DELIVERED' })).toBe(false);
  });
});

describe('columnsOf', () => {
  test('oldest first, capped, with the rest counted', () => {
    const s = load([
      ticket(1, 'Placed', 10),
      ticket(2, 'Placed', 300),
      ticket(3, 'Placed', 100),
      ticket(4, 'Claimed', 5),
    ]);
    const [placed, claimed, pickedUp] = columnsOf(s, 1000, 2);
    expect(placed.shown.map((t) => t.id)).toEqual([2, 3]);
    expect(placed.hidden).toBe(1);
    expect(placed.total).toBe(3);
    expect(claimed.total).toBe(1);
    expect(pickedUp.total).toBe(0);
  });

  test('age counts on from the fetch, on the browser clock', () => {
    const s = load([ticket(1, 'Placed', 60)], initialBoard, 5000);
    expect(ticketAgeMs(s.tickets[1], 15000)).toBe(70000);
  });
});
