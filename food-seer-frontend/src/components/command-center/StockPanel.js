import React from 'react';

// Foods below the low-stock threshold, lowest first, each with a level bar
// (full = twice the threshold). An item flashes when stock.low arrives.
const StockPanel = ({ items, threshold, flashing }) => (
  <section className="cc-panel cc-stock" aria-label="Low stock">
    <h2>
      📦 Low stock <span className="cc-count">{items.length}</span>
    </h2>
    {items.length === 0 ? (
      <p className="cc-empty">Everything is above {threshold}.</p>
    ) : (
      <ul>
        {items.map((item) => {
          const pct = Math.max(0, Math.min(100, (item.amount / (threshold * 2)) * 100));
          const critical = item.amount <= Math.ceil(threshold / 2);
          return (
            <li
              key={item.foodId}
              className={`cc-stock-item${flashing.has(item.foodId) ? ' flash' : ''}`}
              data-testid={`stock-${item.foodId}`}
            >
              <span className="cc-stock-name">{item.name}</span>
              <span className="cc-stock-amount">
                {critical && <span aria-hidden="true">⛔ </span>}
                {item.amount} left
              </span>
              <span
                className="cc-level"
                role="meter"
                aria-valuemin={0}
                aria-valuemax={threshold * 2}
                aria-valuenow={item.amount}
                aria-label={`${item.name} stock`}
              >
                <span
                  className={`cc-level-fill${critical ? ' critical' : ''}`}
                  style={{ width: `${pct}%` }}
                />
                <span
                  className="cc-level-mark"
                  style={{ left: '50%' }}
                  title={`Threshold ${threshold}`}
                />
              </span>
            </li>
          );
        })}
      </ul>
    )}
  </section>
);

export default StockPanel;
