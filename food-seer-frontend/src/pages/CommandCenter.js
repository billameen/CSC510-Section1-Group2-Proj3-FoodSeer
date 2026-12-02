import React, { useCallback, useEffect, useReducer, useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { getOpsBoard, getOpsSummary } from '../services/api';
import { LiveStatus, useLiveEvents } from '../live/LiveUpdates';
import { LEAVE_MS, boardReducer, initialBoard, needsRefetch } from '../data/ticketBoard';
import { formatMinutes } from '../data/ticketAge';
import TicketBoard from '../components/command-center/TicketBoard';
import KpiTile from '../components/command-center/KpiTile';
import OpsCharts from '../components/command-center/OpsCharts';
import StockPanel from '../components/command-center/StockPanel';
import IncidentTicker from '../components/command-center/IncidentTicker';
import { createChime } from '../components/command-center/chime';
import '../components/command-center/chartSetup';

// How often the summary is re-read. Live events update the board, stock and
// incidents instantly; the numbers and charts catch up on this timer and
// whenever the live stream recovers.
export const SUMMARY_REFRESH_MS = 30000;
const FLASH_MS = 3000;

const WINDOWS = [
  { value: 'today', label: 'Today', suffix: 'today' },
  { value: '24h', label: '24 h', suffix: '· 24 h' },
  { value: '7d', label: '7 days', suffix: '· 7 days' },
];

const DEFAULT_CONFIG = {
  targetMinutes: 45,
  lowStockThreshold: 10,
  ticketAmberMinutes: 10,
  ticketRedMinutes: 20,
  boardColumnCap: 5,
};

const percent = (value) => (value === null || value === undefined ? '—' : `${value}%`);
const money = (value) =>
  `$${Number(value || 0).toLocaleString(undefined, { minimumFractionDigits: 0, maximumFractionDigits: 0 })}`;
const dayLabel = (iso) =>
  new Date(`${iso}T00:00:00`).toLocaleDateString(undefined, { weekday: 'short' });

const CommandCenter = () => {
  const navigate = useNavigate();
  const [windowSel, setWindowSel] = useState('today');
  const [summary, setSummary] = useState(null);
  const [error, setError] = useState('');
  const [board, dispatch] = useReducer(boardReducer, initialBoard);
  const [stock, setStock] = useState([]);
  const [flashing, setFlashing] = useState(() => new Set());
  const [incidents, setIncidents] = useState([]);
  const [kiosk, setKiosk] = useState(false);
  const [soundOn, setSoundOn] = useState(false);

  const boardRef = useRef(board);
  boardRef.current = board;
  const windowRef = useRef(windowSel);
  windowRef.current = windowSel;
  const chime = useRef(null);
  const timers = useRef(new Set());
  const boardFetch = useRef({ running: false, again: false });

  const later = useCallback((fn, ms) => {
    const id = setTimeout(() => {
      timers.current.delete(id);
      fn();
    }, ms);
    timers.current.add(id);
  }, []);

  const loadSummary = useCallback(async () => {
    try {
      const next = await getOpsSummary(windowRef.current);
      setSummary(next);
      setStock(next.lowStock);
      setIncidents(next.openIncidents);
      setError('');
    } catch (e) {
      setError(e.message || 'Failed to load the Command Center summary');
    }
  }, []);

  // One board read at a time; a request that comes in meanwhile runs once after.
  const loadBoard = useCallback(async () => {
    if (boardFetch.current.running) {
      boardFetch.current.again = true;
      return;
    }
    boardFetch.current.running = true;
    try {
      do {
        boardFetch.current.again = false;
        const next = await getOpsBoard();
        dispatch({ type: 'loaded', board: next, at: Date.now() });
      } while (boardFetch.current.again);
    } catch (e) {
      setError(e.message || 'Failed to load the ticket board');
    } finally {
      boardFetch.current.running = false;
    }
  }, []);

  useEffect(() => {
    loadBoard();
  }, [loadBoard]);

  useEffect(() => {
    loadSummary();
    const id = setInterval(loadSummary, SUMMARY_REFRESH_MS);
    return () => clearInterval(id);
  }, [loadSummary, windowSel]);

  useEffect(() => {
    const pending = timers.current;
    return () => {
      pending.forEach(clearTimeout);
      if (chime.current) chime.current.close();
    };
  }, []);

  useLiveEvents(['order.event', 'stock.low', 'incident.reported', 'resync', 'poll'], (event) => {
    if (event.type === 'order.event') {
      const data = event.data || {};
      if (needsRefetch(boardRef.current, data)) loadBoard();
      dispatch({ type: 'event', data });
      if (data.event === 'DELIVERED' || data.event === 'CANCELLED') {
        later(() => dispatch({ type: 'remove', id: data.orderId }), LEAVE_MS);
      }
      if (data.event === 'PLACED' && chime.current) chime.current.play();
    } else if (event.type === 'stock.low') {
      const { foodId, foodName, amount, threshold } = event.data || {};
      setStock((items) =>
        [
          ...items.filter((i) => i.foodId !== foodId),
          { foodId, name: foodName, amount, threshold },
        ].sort((a, b) => a.amount - b.amount || a.name.localeCompare(b.name)),
      );
      setFlashing((s) => new Set(s).add(foodId));
      later(
        () =>
          setFlashing((s) => {
            const next = new Set(s);
            next.delete(foodId);
            return next;
          }),
        FLASH_MS,
      );
    } else if (event.type === 'incident.reported') {
      const d = event.data || {};
      setIncidents((list) =>
        list.some((i) => i.id === d.incidentId)
          ? list
          : [
              {
                id: d.incidentId,
                allergen: d.allergen,
                status: d.status,
                exposedOrderCount: d.exposedOrderCount,
                isNew: true,
              },
              ...list,
            ],
      );
    } else {
      // resync after a gap, or a fallback poll: re-read everything.
      loadBoard();
      loadSummary();
    }
  });

  // The app shell centres and pads every page; this page uses the full width.
  useEffect(() => {
    document.body.classList.add('cc-page');
    return () => document.body.classList.remove('cc-page');
  }, []);

  // Kiosk mode: full screen, no nav, dark and large.
  useEffect(() => {
    document.body.classList.toggle('cc-kiosk', kiosk);
    return () => document.body.classList.remove('cc-kiosk');
  }, [kiosk]);

  useEffect(() => {
    const onChange = () => {
      if (!document.fullscreenElement) setKiosk(false);
    };
    document.addEventListener('fullscreenchange', onChange);
    return () => document.removeEventListener('fullscreenchange', onChange);
  }, []);

  const toggleKiosk = () => {
    if (kiosk) {
      setKiosk(false);
      if (document.fullscreenElement && document.exitFullscreen)
        document.exitFullscreen().catch(() => {});
      return;
    }
    setKiosk(true);
    const el = document.documentElement;
    if (el.requestFullscreen) el.requestFullscreen().catch(() => {});
  };

  const enableSound = () => {
    if (soundOn) {
      if (chime.current) chime.current.close();
      chime.current = null;
      setSoundOn(false);
      return;
    }
    chime.current = createChime();
    if (chime.current) {
      chime.current.play();
      setSoundOn(true);
    }
  };

  const config = summary ? summary.config : DEFAULT_CONFIG;
  const suffix = WINDOWS.find((w) => w.value === windowSel).suffix;
  const spark = (pick) =>
    summary ? summary.daily.map((d) => ({ label: dayLabel(d.date), value: pick(d) })) : [];
  const total = summary ? summary.stages.find((s) => s.stage === 'total') : null;

  return (
    <div className={`command-center${kiosk ? ' kiosk' : ''}`}>
      <header className="cc-header">
        <h1>
          🍳 Kitchen Command Center <LiveStatus />
        </h1>
        <div className="cc-controls">
          <div className="cc-windows" role="group" aria-label="Time window">
            {WINDOWS.map((w) => (
              <button
                key={w.value}
                type="button"
                className={windowSel === w.value ? 'active' : ''}
                aria-pressed={windowSel === w.value}
                onClick={() => setWindowSel(w.value)}
              >
                {w.label}
              </button>
            ))}
          </div>
          <button type="button" onClick={enableSound} aria-pressed={soundOn}>
            {soundOn ? '🔔 Sound on' : '🔕 Enable sound'}
          </button>
          <button type="button" onClick={toggleKiosk} aria-pressed={kiosk}>
            {kiosk ? '✕ Exit kiosk' : '⛶ Kiosk mode'}
          </button>
        </div>
      </header>

      {error && (
        <div className="cc-error" role="alert">
          {error}
        </div>
      )}

      {summary ? (
        <section className="cc-kpis" aria-label="Key numbers">
          <KpiTile
            label={`Orders ${suffix}`}
            value={summary.totals.orders}
            sub={`${summary.totals.open} open now`}
            points={spark((d) => d.orders)}
            format={(v) => `${v} orders`}
            dark={kiosk}
          />
          <KpiTile
            label="Avg delivery"
            value={formatMinutes(summary.totals.avgDeliverySeconds)}
            sub={
              total && total.p90Seconds != null
                ? `p90 ${formatMinutes(total.p90Seconds)}`
                : 'placed → delivered'
            }
            points={spark((d) =>
              d.avgDeliverySeconds == null ? null : Math.round(d.avgDeliverySeconds / 60),
            )}
            format={(v) => `${v} min`}
            dark={kiosk}
          />
          <KpiTile
            label="On time"
            value={percent(summary.totals.onTimePercent)}
            sub={`within ${config.targetMinutes} min`}
            points={spark((d) => d.onTimePercent)}
            format={(v) => `${v}%`}
            dark={kiosk}
          />
          <KpiTile
            label={`Revenue ${suffix}`}
            value={money(summary.totals.revenue)}
            sub="cancelled orders excluded"
            points={spark((d) => Number(d.revenue))}
            format={(v) => money(v)}
            dark={kiosk}
          />
          <KpiTile
            label="Cancel rate"
            value={percent(summary.totals.cancelRate)}
            sub={`${summary.totals.cancelled} cancelled`}
            points={spark((d) => d.cancelRate)}
            format={(v) => `${v}%`}
            dark={kiosk}
          />
        </section>
      ) : (
        !error && <p className="cc-loading">Loading…</p>
      )}

      <div className="cc-main">
        <TicketBoard
          board={board}
          cap={config.boardColumnCap}
          amberMinutes={config.ticketAmberMinutes}
          redMinutes={config.ticketRedMinutes}
        />
        <aside className="cc-side">
          <StockPanel items={stock} threshold={config.lowStockThreshold} flashing={flashing} />
          <IncidentTicker incidents={incidents} onOpen={() => navigate('/allergy-incidents')} />
        </aside>
      </div>

      {summary && <OpsCharts summary={summary} dark={kiosk} />}
    </div>
  );
};

export default CommandCenter;
