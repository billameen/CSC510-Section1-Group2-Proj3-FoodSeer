import {
  Chart as ChartJS,
  BarElement,
  CategoryScale,
  Filler,
  Legend,
  LineElement,
  LinearScale,
  PointElement,
  Tooltip,
} from 'chart.js';

// Registered once for every Command Center chart. Filler is for the sparklines.
ChartJS.register(
  CategoryScale,
  LinearScale,
  BarElement,
  PointElement,
  LineElement,
  Filler,
  Tooltip,
  Legend,
);

// Categorical slots 1 and 2 of the reference palette (validated for
// colorblind separation), stepped for each surface. Text and grid stay in
// neutral inks, never the series color.
export const chartTheme = (dark) => ({
  series1: dark ? '#338ced' : '#257de0',
  series2: dark ? '#e76624' : '#f47230',
  text: dark ? '#9c9c9c' : '#666666',
  grid: dark ? 'rgba(255,255,255,0.08)' : 'rgba(0,0,0,0.08)',
  surface: dark ? '#191919' : '#ffffff',
});

export const withAlpha = (hex, alpha) => {
  const n = parseInt(hex.slice(1), 16);
  return `rgba(${(n >> 16) & 255}, ${(n >> 8) & 255}, ${n & 255}, ${alpha})`;
};
