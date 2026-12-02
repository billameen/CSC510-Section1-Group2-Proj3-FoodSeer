import React from 'react';
import Ticket from './Ticket';
import useNow from './useNow';
import { columnsOf } from '../../data/ticketBoard';

// Placed, Claimed and Picked Up columns, oldest ticket first, at most cap
// tickets each, then "+N more".
const TicketBoard = ({ board, cap, amberMinutes, redMinutes }) => {
  const now = useNow(1000);
  const columns = columnsOf(board, now, cap);

  return (
    <section className="cc-board" aria-label="Ticket board">
      {columns.map((column) => (
        <div className="cc-column" key={column.status} data-testid={`column-${column.status}`}>
          <h2 className="cc-column-title">
            {column.status} <span className="cc-count">{column.total}</span>
          </h2>
          <ul className="cc-ticket-list">
            {column.shown.map((ticket) => (
              <Ticket
                // A new key on every move remounts the ticket, which replays the slide-in.
                key={`${ticket.id}-${ticket.moves}`}
                ticket={ticket}
                now={now}
                amberMinutes={amberMinutes}
                redMinutes={redMinutes}
              />
            ))}
          </ul>
          {column.hidden > 0 && <div className="cc-more">+{column.hidden} more</div>}
          {column.total === 0 && column.shown.length === 0 && (
            <div className="cc-empty">No orders</div>
          )}
        </div>
      ))}
    </section>
  );
};

export default TicketBoard;
