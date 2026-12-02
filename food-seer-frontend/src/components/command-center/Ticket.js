import React from 'react';
import { TICKET_LEVELS, formatAge, ticketLevel } from '../../data/ticketAge';
import { ticketAgeMs } from '../../data/ticketBoard';

// One order on the board: items, allergy badge, driver and an age timer
// that turns amber, then red. Status colors always come with an icon and a
// label, never color alone.
const Ticket = ({ ticket, now, amberMinutes, redMinutes }) => {
  const ageMs = ticketAgeMs(ticket, now);
  const level = ticketLevel(ageMs, amberMinutes, redMinutes);
  const { icon, label } = TICKET_LEVELS[level];
  const leaving = ticket.leaving ? ` leaving ${ticket.leaving}` : '';

  return (
    <li
      className={`cc-ticket level-${level}${leaving}`}
      data-testid={`ticket-${ticket.id}`}
      data-level={level}
    >
      <div className="cc-ticket-head">
        <span className="cc-ticket-id">#{ticket.id}</span>
        <span className="cc-ticket-age" title={label}>
          {icon && <span aria-hidden="true">{icon} </span>}
          <span className="cc-visually-hidden">{label}, </span>
          {formatAge(ageMs)}
        </span>
      </div>
      <div
        className="cc-ticket-items"
        title={ticket.items.map((i) => `${i.quantity}× ${i.name}`).join(', ')}
      >
        {ticket.items.map((item, i) => (
          <span key={item.name}>
            {i > 0 && ', '}
            {item.quantity > 1 && <strong>{item.quantity}× </strong>}
            {item.name}
          </span>
        ))}
      </div>
      <div className="cc-ticket-foot">
        {ticket.driverUsername && <span className="cc-driver">🚗 {ticket.driverUsername}</span>}
        {ticket.allergy && (
          <span className="cc-allergy" title={ticket.allergyRestrictions || ''}>
            ⚠️ {ticket.allergyRestrictions || 'Allergy'}
            <span className="cc-handoff">
              {' '}
              · Staff {ticket.staffAcknowledged ? '✓' : '✗'} · Driver{' '}
              {ticket.driverAcknowledged ? '✓' : '✗'}
            </span>
          </span>
        )}
      </div>
      {ticket.leaving === 'delivered' && <div className="cc-ticket-banner">✓ Delivered</div>}
      {ticket.leaving === 'cancelled' && <div className="cc-ticket-banner">✕ Cancelled</div>}
    </li>
  );
};

export default Ticket;
