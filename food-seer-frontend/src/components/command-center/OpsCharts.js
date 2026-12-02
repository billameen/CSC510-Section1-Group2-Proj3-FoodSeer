import React from 'react';
import { Bar, Line } from 'react-chartjs-2';
import { chartTheme } from './chartSetup';

const HOURS = Array.from({ length: 24 }, (_, h) => {
  if (h === 0) return '12a';
  if (h === 12) return '12p';
  return h < 12 ? `${h}a` : `${h - 12}p`;
});

const minutes = (seconds) =>
  seconds === null || seconds === undefined ? null : Math.round(seconds / 6) / 10;

const baseOptions = (theme, dark) => ({
  responsive: true,
  maintainAspectRatio: false,
  animation: false,
  plugins: {
    legend: {
      position: 'top',
      align: 'start',
      labels: { color: theme.text, boxWidth: 12, boxHeight: 12, font: { size: dark ? 15 : 12 } },
    },
    tooltip: { mode: 'index', intersect: false },
  },
  scales: {
    x: { ticks: { color: theme.text, font: { size: dark ? 14 : 12 } }, grid: { display: false } },
    y: {
      beginAtZero: true,
      ticks: { color: theme.text, precision: 0, font: { size: dark ? 14 : 12 } },
      grid: { color: theme.grid },
    },
  },
});

// Orders per hour (today vs yesterday), the stage-time breakdown, and the
// top dishes. All from /api/ops/summary.
const OpsCharts = ({ summary, dark }) => {
  const theme = chartTheme(dark);
  const options = baseOptions(theme, dark);

  const perHour = {
    labels: HOURS,
    datasets: [
      {
        label: 'Today',
        data: summary.ordersPerHour.today,
        borderColor: theme.series1,
        backgroundColor: theme.series1,
        borderWidth: 2,
        pointRadius: 0,
        pointHoverRadius: 4,
        tension: 0.25,
      },
      {
        label: 'Yesterday',
        data: summary.ordersPerHour.yesterday,
        borderColor: theme.series2,
        backgroundColor: theme.series2,
        borderWidth: 2,
        borderDash: [6, 4],
        pointRadius: 0,
        pointHoverRadius: 4,
        tension: 0.25,
      },
    ],
  };

  const stages = summary.stages.filter((s) => s.stage !== 'total');
  const stageData = {
    labels: stages.map((s) => s.label),
    datasets: [
      {
        label: 'Average',
        data: stages.map((s) => minutes(s.avgSeconds)),
        backgroundColor: theme.series1,
        borderRadius: 4,
        borderSkipped: 'start',
        barPercentage: 0.7,
      },
      {
        label: 'p90',
        data: stages.map((s) => minutes(s.p90Seconds)),
        backgroundColor: theme.series2,
        borderRadius: 4,
        borderSkipped: 'start',
        barPercentage: 0.7,
      },
    ],
  };
  const stageOptions = {
    ...options,
    indexAxis: 'y',
    plugins: {
      ...options.plugins,
      tooltip: {
        ...options.plugins.tooltip,
        callbacks: { label: (ctx) => `${ctx.dataset.label}: ${ctx.parsed.x} min` },
      },
    },
    scales: {
      x: { ...options.scales.y, title: { display: true, text: 'minutes', color: theme.text } },
      y: { ticks: options.scales.x.ticks, grid: { display: false } },
    },
  };

  const dishes = {
    labels: summary.topDishes.map((d) => d.name),
    datasets: [
      {
        label: 'Units ordered',
        data: summary.topDishes.map((d) => d.quantity),
        backgroundColor: theme.series1,
        borderRadius: 4,
        borderSkipped: 'start',
        barPercentage: 0.7,
      },
    ],
  };
  const dishOptions = { ...options, plugins: { ...options.plugins, legend: { display: false } } };

  return (
    <section className="cc-charts" aria-label="Charts">
      <div className="cc-chart">
        <h3>Orders per hour</h3>
        <div className="cc-chart-body">
          <Line
            data={perHour}
            options={{ ...options, interaction: { mode: 'index', intersect: false } }}
          />
        </div>
      </div>
      <div className="cc-chart">
        <h3>Time per stage</h3>
        <div className="cc-chart-body">
          <Bar data={stageData} options={stageOptions} />
        </div>
      </div>
      <div className="cc-chart">
        <h3>Top dishes (units)</h3>
        <div className="cc-chart-body">
          {summary.topDishes.length ? (
            <Bar data={dishes} options={dishOptions} />
          ) : (
            <p className="cc-empty">No orders yet</p>
          )}
        </div>
      </div>
    </section>
  );
};

export default OpsCharts;
