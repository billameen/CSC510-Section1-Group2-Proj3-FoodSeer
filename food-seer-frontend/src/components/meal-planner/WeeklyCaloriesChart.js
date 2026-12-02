import React from 'react';
import {
  Chart as ChartJS,
  BarController,
  BarElement,
  CategoryScale,
  Legend,
  LineController,
  LineElement,
  LinearScale,
  PointElement,
  Tooltip,
} from 'chart.js';
import { Chart } from 'react-chartjs-2';
import { STATUS_COLORS, weekdayShort } from './planUtils';

// A bar chart with a target line needs both controllers registered.
ChartJS.register(
  BarController,
  LineController,
  BarElement,
  LineElement,
  PointElement,
  CategoryScale,
  LinearScale,
  Tooltip,
  Legend,
);

/** Planned calories per day as bars colored by how close each day is, against the daily target line. */
const WeeklyCaloriesChart = ({ days }) => {
  const data = {
    labels: days.map((d) => weekdayShort(d.date)),
    datasets: [
      {
        type: 'bar',
        label: 'Planned kcal',
        data: days.map((d) => d.calories),
        backgroundColor: days.map((d) => STATUS_COLORS[d.status] || '#999999'),
        borderRadius: 4,
      },
      {
        type: 'line',
        label: 'Target',
        data: days.map((d) => d.target),
        borderColor: '#333333',
        borderDash: [6, 4],
        borderWidth: 2,
        pointRadius: 0,
      },
    ],
  };
  const options = {
    responsive: true,
    maintainAspectRatio: false,
    plugins: { legend: { position: 'bottom' } },
    scales: { y: { beginAtZero: true, title: { display: true, text: 'kcal' } } },
  };
  return (
    <div className="mp-chart" aria-label="Planned calories by day">
      <Chart type="bar" data={data} options={options} />
    </div>
  );
};

export default WeeklyCaloriesChart;
