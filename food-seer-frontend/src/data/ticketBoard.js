// State for the Command Center ticket board, kept as a reducer so live
// events can be applied the moment they arrive and tested without React.
//
// A ticket's age is worked out from the browser's clock: ageSeconds at fetch
// time plus the time since, so a server clock that differs from the
// browser's doesn't skew the timers.

export const BOARD_COLUMNS = ['Placed', 'Claimed', 'Picked Up'];

// How long a Delivered or Cancelled ticket stays to animate off the board.
export const LEAVE_MS = 600;

export const initialBoard = { tickets: {}, loaded: false };

const STATUS_FOR_EVENT = { PLACED: 'Placed', CLAIMED: 'Claimed', PICKED_UP: 'Picked Up' };

export const boardReducer = (state, action) => {
  switch (action.type) {
    case 'loaded': {
      const tickets = {};
      action.board.tickets.forEach((t) => {
        const previous = state.tickets[t.id];
        tickets[t.id] = {
          ...t,
          baseAgeMs: t.ageSeconds * 1000,
          fetchedAt: action.at,
          // Keep the move counter so a refetch doesn't replay the slide-in.
          moves:
            previous && previous.status === t.status
              ? previous.moves
              : previous
                ? previous.moves + 1
                : 0,
          leaving: false,
        };
      });
      // A ticket that is animating off stays until its timer removes it.
      Object.values(state.tickets).forEach((t) => {
        if (t.leaving && !tickets[t.id]) tickets[t.id] = t;
      });
      return { tickets, loaded: true };
    }
    case 'event': {
      const { orderId, event, driverUsername } = action.data || {};
      const ticket = state.tickets[orderId];
      if (!ticket) return state;
      if (event === 'DELIVERED' || event === 'CANCELLED') {
        return {
          ...state,
          tickets: {
            ...state.tickets,
            [orderId]: { ...ticket, leaving: event === 'DELIVERED' ? 'delivered' : 'cancelled' },
          },
        };
      }
      const status = STATUS_FOR_EVENT[event];
      if (!status || status === ticket.status) return state;
      return {
        ...state,
        tickets: {
          ...state.tickets,
          [orderId]: {
            ...ticket,
            status,
            driverUsername: driverUsername ?? ticket.driverUsername,
            moves: ticket.moves + 1,
          },
        },
      };
    }
    case 'remove': {
      if (!state.tickets[action.id]) return state;
      const tickets = { ...state.tickets };
      delete tickets[action.id];
      return { ...state, tickets };
    }
    default:
      return state;
  }
};

// Does this order event need a refetch? The payload has no items, so a new
// order has to be read from the server; so does a hand-off acknowledgment,
// which changes badges the payload doesn't describe.
export const needsRefetch = (state, data) => {
  if (!data) return false;
  if (data.event === 'ALLERGY_ACKNOWLEDGED') return true;
  if (data.event === 'DELIVERED' || data.event === 'CANCELLED') return false;
  return !state.tickets[data.orderId];
};

export const ticketAgeMs = (ticket, now) => ticket.baseAgeMs + (now - ticket.fetchedAt);

// Tickets per column, oldest first, with the shown ones capped.
export const columnsOf = (state, now, cap) =>
  BOARD_COLUMNS.map((status) => {
    const all = Object.values(state.tickets)
      .filter((t) => t.status === status)
      .sort((a, b) => ticketAgeMs(b, now) - ticketAgeMs(a, now) || a.id - b.id);
    return {
      status,
      shown: all.slice(0, cap),
      hidden: Math.max(0, all.length - cap),
      total: all.filter((t) => !t.leaving).length,
    };
  });
