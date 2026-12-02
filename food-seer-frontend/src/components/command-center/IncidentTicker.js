import React from 'react';

const LABELS = {
  PENDING_REVIEW: '🔎 Waiting for review',
  ACTIVE: '⏳ Needs a response',
};

// Open allergy incidents, newest first. New incident.reported events slide in
// at the top. Clicking one opens Allergy Incidents.
const IncidentTicker = ({ incidents, onOpen }) => (
  <section className="cc-panel cc-incidents" aria-label="Incidents">
    <h2>
      ⚠️ Incidents <span className="cc-count">{incidents.length}</span>
    </h2>
    {incidents.length === 0 ? (
      <p className="cc-empty">No open incidents.</p>
    ) : (
      <ul>
        {incidents.map((incident) => (
          <li key={incident.id} className={`cc-incident${incident.isNew ? ' new' : ''}`}>
            <button type="button" onClick={onOpen} data-testid={`incident-${incident.id}`}>
              <strong>{incident.allergen}</strong>
              <span>{LABELS[incident.status] || incident.status}</span>
              {incident.exposedOrderCount != null && (
                <span>{incident.exposedOrderCount} orders exposed</span>
              )}
            </button>
          </li>
        ))}
      </ul>
    )}
  </section>
);

export default IncidentTicker;
