import React from 'react';
import { Line } from 'react-chartjs-2';
import { chartTheme, withAlpha } from './chartSetup';

// A headline number with a 7-day sparkline under it. The sparkline is a
// single series (no legend); its tooltip shows each day's value.
const KpiTile = ({ label, value, sub, points, format, dark }) => {
  const theme = chartTheme(dark);
  const data = {
    labels: points.map((p) => p.label),
    datasets: [
      {
        label,
        data: points.map((p) => p.value),
        borderColor: theme.series1,
        backgroundColor: withAlpha(theme.series1, 0.15),
        borderWidth: 2,
        fill: true,
        tension: 0.3,
        pointRadius: 0,
        pointHoverRadius: 4,
        spanGaps: true,
      },
    ],
  };
  const options = {
    responsive: true,
    maintainAspectRatio: false,
    animation: false,
    interaction: { mode: 'index', intersect: false },
    plugins: {
      legend: { display: false },
      tooltip: {
        callbacks: { label: (ctx) => (ctx.parsed.y === null ? 'No data' : format(ctx.parsed.y)) },
      },
    },
    scales: { x: { display: false }, y: { display: false, beginAtZero: true } },
  };

  return (
    <div className="cc-kpi" role="group" aria-label={label}>
      <div className="cc-kpi-label">{label}</div>
      <div className="cc-kpi-value">{value}</div>
      {sub && <div className="cc-kpi-sub">{sub}</div>}
      <div className="cc-spark" aria-label={`${label}, last 7 days`}>
        <Line data={data} options={options} />
      </div>
    </div>
  );
};

export default KpiTile;
