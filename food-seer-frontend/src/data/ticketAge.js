// Ticket age on the Command Center board. A ticket turns amber at
// amberMinutes and red at redMinutes (foodseer.ops.ticket-*-minutes, sent by
// /api/ops/summary as config).

export const TICKET_LEVELS = {
  ok: { label: 'On track', icon: '' },
  amber: { label: 'Running long', icon: '⚠' },
  red: { label: 'Late', icon: '⛔' },
};

export const ticketLevel = (ageMs, amberMinutes, redMinutes) => {
  const minutes = ageMs / 60000;
  if (minutes >= redMinutes) return 'red';
  if (minutes >= amberMinutes) return 'amber';
  return 'ok';
};

// "4:07" under an hour, "1:02:09" past it.
export const formatAge = (ageMs) => {
  const total = Math.max(0, Math.floor(ageMs / 1000));
  const h = Math.floor(total / 3600);
  const m = Math.floor((total % 3600) / 60);
  const s = String(total % 60).padStart(2, '0');
  return h > 0 ? `${h}:${String(m).padStart(2, '0')}:${s}` : `${m}:${s}`;
};

// "34 min" for a duration in seconds, or an em dash when there is none.
export const formatMinutes = (seconds) =>
  seconds === null || seconds === undefined ? '—' : `${Math.round(seconds / 60)} min`;
