// Small helpers shared by the meal planner page and its pieces.

export const MEAL_TYPES = [
  { value: 'BREAKFAST', label: 'Breakfast' },
  { value: 'LUNCH', label: 'Lunch' },
  { value: 'DINNER', label: 'Dinner' },
];

// Today's date as 'YYYY-MM-DD' in the browser's time zone.
export const todayIso = (now = new Date()) => {
  const pad = (n) => String(n).padStart(2, '0');
  return `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`;
};

// 'YYYY-MM-DD' -> a Date at local midnight (new Date('2026-12-02') would be UTC).
const parseIso = (iso) => {
  const [y, m, d] = iso.split('-').map(Number);
  return new Date(y, m - 1, d);
};

export const weekdayShort = (iso) =>
  parseIso(iso).toLocaleDateString('en-US', { weekday: 'short' });

export const weekdayLong = (iso) => parseIso(iso).toLocaleDateString('en-US', { weekday: 'long' });

export const dayOfMonth = (iso) =>
  parseIso(iso).toLocaleDateString('en-US', { month: 'short', day: 'numeric' });

// 'CHICKEN WRAP' -> 'Chicken Wrap'
export const titleCase = (name) =>
  (name || '')
    .toLowerCase()
    .replace(/(^|[^a-z0-9])([a-z])/g, (m, sep, ch) => sep + ch.toUpperCase());

export const mealLabel = (mealType) =>
  (MEAL_TYPES.find((m) => m.value === mealType) || { label: mealType }).label;

// Day colors: green within 10% of the target, amber within 20%, red otherwise.
export const STATUS_COLORS = { GREEN: '#0aac23', AMBER: '#fbb315', RED: '#dc3c3d' };

export const STATUS_WORDS = { GREEN: 'on target', AMBER: 'close to target', RED: 'off target' };

// A meal the customer may still swap, drag or lock: it has dishes, its day
// isn't over, and it isn't locked, ordered or eaten. The server checks again.
export const canChange = (meal, date, today) =>
  meal.dishes.length > 0 && !meal.locked && meal.orderId == null && !meal.eaten && date >= today;

// A slot a meal may be dragged onto: same rules, but it may be empty.
export const canDropOn = (meal, date, today) =>
  !meal.skipped && !meal.locked && meal.orderId == null && !meal.eaten && date >= today;

export const canOrder = (meal, date, today) =>
  meal.dishes.length > 0 && meal.orderId == null && !meal.eaten && date >= today;

export const slotKey = (date, mealType) => `${date}|${mealType}`;
