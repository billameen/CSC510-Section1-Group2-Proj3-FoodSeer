import React, { useCallback, useEffect, useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import {
  generateMealPlan,
  getCurrentMealPlan,
  lockPlannedMeal,
  markPlannedMealEaten,
  movePlannedMeal,
  orderPlannedDay,
  orderPlannedMeal,
  swapPlannedMeal,
  tweakMealPlan,
} from '../services/api';
import MealCard from '../components/meal-planner/MealCard';
import WeeklyCaloriesChart from '../components/meal-planner/WeeklyCaloriesChart';
import {
  MEAL_TYPES,
  STATUS_COLORS,
  STATUS_WORDS,
  canOrder,
  dayOfMonth,
  mealLabel,
  slotKey,
  todayIso,
  weekdayLong,
  weekdayShort,
} from '../components/meal-planner/planUtils';

// How long a swapped meal keeps its highlight.
export const SWAP_FLASH_MS = 700;

const settingsFrom = (plan) => ({
  dailyCalorieTarget: plan ? String(plan.dailyCalorieTarget) : '',
  weeklyPriceCap: plan && plan.weeklyPriceCap != null ? String(plan.weeklyPriceCap) : '',
  skipMeals: plan ? plan.skipMeals : [],
});

/**
 * Weekly meal planner (Milestone 7): a 7 x 3 grid of the customer's planned
 * meals with daily calorie bars, the week's cost, and swap, lock, drag, order
 * and "mark eaten" on each meal. Every change goes to the server, which plans
 * from the safe, in-stock menu and checks every rule again; this page only
 * shows what it answers.
 */
const MealPlanner = () => {
  const navigate = useNavigate();
  const [plan, setPlan] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const [busy, setBusy] = useState(null);
  const [flash, setFlash] = useState(null);
  const [settings, setSettings] = useState(settingsFrom(null));
  const [tweakText, setTweakText] = useState('');
  const [tweakResult, setTweakResult] = useState(null);
  const dragged = useRef(null);
  const flashTimer = useRef(null);
  const today = todayIso();

  const show = useCallback((next) => {
    setPlan(next);
    setSettings(settingsFrom(next));
  }, []);

  useEffect(() => {
    let cancelled = false;
    getCurrentMealPlan()
      .then((p) => !cancelled && show(p))
      .catch((e) => {
        if (!cancelled && e.status !== 404) {
          setError(e.message);
        }
      })
      .finally(() => !cancelled && setLoading(false));
    return () => {
      cancelled = true;
      clearTimeout(flashTimer.current);
    };
  }, [show]);

  // Runs one server call, shows the plan it returns, and reports errors in words.
  const run = async (key, call, done) => {
    setBusy(key);
    setError('');
    setNotice('');
    try {
      const next = await call();
      show(next);
      if (done) setNotice(done);
      return true;
    } catch (e) {
      setError(e.message);
      return false;
    } finally {
      setBusy(null);
    }
  };

  const handleGenerate = (e) => {
    e.preventDefault();
    const body = { skipMeals: settings.skipMeals };
    if (settings.dailyCalorieTarget !== '')
      body.dailyCalorieTarget = Number(settings.dailyCalorieTarget);
    if (settings.weeklyPriceCap !== '') {
      body.weeklyPriceCap = Number(settings.weeklyPriceCap);
    } else if (plan) {
      body.weeklyPriceCap = 0; // cleared on an existing plan: remove the cap
    }
    setTweakResult(null);
    run(
      'generate',
      () => generateMealPlan(body),
      plan
        ? 'Week replanned. Locked, ordered and eaten meals stayed put.'
        : 'Your week is planned.',
    );
  };

  const toggleSkip = (mealType) => {
    setSettings((s) => ({
      ...s,
      skipMeals: s.skipMeals.includes(mealType)
        ? s.skipMeals.filter((m) => m !== mealType)
        : [...s.skipMeals, mealType],
    }));
  };

  const handleSwap = async (date, mealType) => {
    const key = slotKey(date, mealType);
    if (await run(key, () => swapPlannedMeal(plan.id, date, mealType))) {
      setFlash(key);
      clearTimeout(flashTimer.current);
      flashTimer.current = setTimeout(() => setFlash(null), SWAP_FLASH_MS);
    }
  };

  const handleLock = (date, mealType, locked) =>
    run(slotKey(date, mealType), () => lockPlannedMeal(plan.id, date, mealType, locked));

  const handleOrder = (date, mealType) =>
    run(
      slotKey(date, mealType),
      () => orderPlannedMeal(plan.id, date, mealType),
      `Ordered ${weekdayLong(date)} ${mealLabel(mealType).toLowerCase()}. Track it under My Orders.`,
    );

  const handleOrderDay = (date) =>
    run(
      `day|${date}`,
      () => orderPlannedDay(plan.id, date),
      `Ordered ${weekdayLong(date)}'s meals as one order. Track it under My Orders.`,
    );

  const handleEaten = (date, mealType) =>
    run(
      slotKey(date, mealType),
      () => markPlannedMealEaten(plan.id, date, mealType),
      `${mealLabel(mealType)} logged for today's calories.`,
    );

  const handleDragStart = (e, date, mealType) => {
    dragged.current = { date, mealType };
    e.dataTransfer.effectAllowed = 'move';
    e.dataTransfer.setData('text/plain', slotKey(date, mealType));
  };

  const handleDrop = (e, date, mealType) => {
    e.preventDefault();
    const from = dragged.current;
    dragged.current = null;
    if (!from || (from.date === date && from.mealType === mealType)) {
      return;
    }
    run(slotKey(date, mealType), () =>
      movePlannedMeal(plan.id, from.date, from.mealType, date, mealType),
    );
  };

  const handleTweak = async (e) => {
    e.preventDefault();
    if (!tweakText.trim()) return;
    setBusy('tweak');
    setError('');
    setNotice('');
    try {
      const result = await tweakMealPlan(plan.id, tweakText.trim());
      show(result.plan);
      setTweakResult(result);
      setTweakText('');
    } catch (err) {
      setTweakResult(null);
      setError(
        err.status === 503
          ? 'The assistant is offline right now. Your plan is unchanged, and you can still edit it by hand.'
          : err.message,
      );
    } finally {
      setBusy(null);
    }
  };

  if (loading) {
    return (
      <div className="recommendations-container">
        <div className="loading">Loading your meal plan…</div>
      </div>
    );
  }

  return (
    <div className="recommendations-container mp-page">
      <div className="recommendations-header">
        <div>
          <h1 className="recommendations-title">Weekly Meal Planner</h1>
          {plan && (
            <p className="mp-muted">
              Week of {weekdayLong(plan.weekStart)}, {dayOfMonth(plan.weekStart)}
            </p>
          )}
        </div>
        <div className="header-actions">
          <button type="button" className="nav-button" onClick={() => navigate('/personal-diet')}>
            Personal Diet
          </button>
        </div>
      </div>

      {error && (
        <div className="error-message mp-message" role="alert">
          {error}
        </div>
      )}
      {notice && (
        <div className="mp-notice mp-message" role="status">
          {notice}
        </div>
      )}

      <form className="user-info-card mp-settings" onSubmit={handleGenerate}>
        <h2>{plan ? 'Plan settings' : 'Plan my week'}</h2>
        <p className="mp-muted">
          Only dishes that are in stock and safe for your saved allergies are planned. Blank fields
          start from your Personal Diet goal and budget preference; clearing the cap on a planned
          week removes it.
        </p>
        <div className="mp-settings-row">
          <label>
            Daily calories
            <input
              type="number"
              min="800"
              max="5000"
              value={settings.dailyCalorieTarget}
              placeholder="Your goal"
              onChange={(e) => setSettings({ ...settings, dailyCalorieTarget: e.target.value })}
            />
          </label>
          <label>
            Weekly cap ($)
            <input
              type="number"
              min="0"
              value={settings.weeklyPriceCap}
              placeholder="No cap"
              onChange={(e) => setSettings({ ...settings, weeklyPriceCap: e.target.value })}
            />
          </label>
          <fieldset className="mp-skip">
            <legend>Skip</legend>
            {MEAL_TYPES.map((m) => (
              <label key={m.value}>
                <input
                  type="checkbox"
                  checked={settings.skipMeals.includes(m.value)}
                  onChange={() => toggleSkip(m.value)}
                />
                {m.label}
              </label>
            ))}
          </fieldset>
          <button type="submit" className="nav-button" disabled={busy != null}>
            {busy === 'generate' ? 'Planning…' : plan ? 'Replan week' : 'Plan my week'}
          </button>
        </div>
      </form>

      {plan && (
        <>
          <section className="user-info-card mp-summary" aria-label="Week summary">
            <p className="mp-summary-text">{plan.summary}</p>
            <p className="mp-cost">
              Week's cost: <strong>${plan.weeklyCost}</strong>
              {plan.weeklyPriceCap != null ? ` of your $${plan.weeklyPriceCap} cap` : ' (no cap)'}
            </p>
            {plan.warnings.length > 0 && (
              <ul className="mp-warnings">
                {plan.warnings.map((w) => (
                  <li key={w}>{w}</li>
                ))}
              </ul>
            )}
          </section>

          <form className="user-info-card mp-assistant" onSubmit={handleTweak}>
            <label htmlFor="mp-tweak">Ask the assistant to adjust your week</label>
            <div className="mp-assistant-row">
              <input
                id="mp-tweak"
                type="text"
                maxLength={500}
                value={tweakText}
                placeholder='e.g. "cheaper, no fish, and skip breakfast"'
                onChange={(e) => setTweakText(e.target.value)}
              />
              <button
                type="submit"
                className="nav-button"
                disabled={busy != null || !tweakText.trim()}
              >
                {busy === 'tweak' ? 'Thinking…' : 'Adjust'}
              </button>
            </div>
            {tweakResult && (
              <ul className="mp-tweak-result">
                {tweakResult.applied.map((a) => (
                  <li key={a} className="mp-applied">
                    ✓ {a}
                  </li>
                ))}
                {tweakResult.ignored.map((i) => (
                  <li key={i} className="mp-muted">
                    {i}
                  </li>
                ))}
              </ul>
            )}
          </form>

          <div className="mp-grid" role="table" aria-label="This week's meals">
            {plan.days.map((day) => {
              const orderable = day.meals.some((m) => canOrder(m, day.date, today));
              const width = Math.min(100, ((day.calories / day.target) * 100) / 1.3);
              return (
                <div
                  key={day.date}
                  className={`mp-day ${day.date === today ? 'mp-day--today' : ''}`}
                  role="rowgroup"
                  data-testid={`day-${day.date}`}
                  data-status={day.status}
                >
                  <div className="mp-day-head" role="row">
                    <div className="mp-day-name">
                      {weekdayShort(day.date)}{' '}
                      <span className="mp-muted">{dayOfMonth(day.date)}</span>
                    </div>
                    <div
                      className="mp-bar"
                      role="meter"
                      aria-label={`${weekdayLong(day.date)}: ${day.calories} of ${day.target} kcal, ${STATUS_WORDS[day.status]}`}
                      aria-valuemin={0}
                      aria-valuemax={Math.round(day.target * 1.3)}
                      aria-valuenow={day.calories}
                    >
                      <div
                        className={`mp-bar-fill mp-${day.status.toLowerCase()}`}
                        data-testid={`bar-${day.date}`}
                        style={{ width: `${width}%`, backgroundColor: STATUS_COLORS[day.status] }}
                      />
                      <div className="mp-bar-target" style={{ left: `${100 / 1.3}%` }} />
                    </div>
                    <div className="mp-day-kcal">
                      {day.calories} / {day.target} kcal
                    </div>
                    {day.warnings.length > 0 && (
                      <ul className="mp-day-warnings">
                        {day.warnings.map((w) => (
                          <li key={w}>{w}</li>
                        ))}
                      </ul>
                    )}
                    {orderable && (
                      <button
                        type="button"
                        className="mp-link"
                        disabled={busy != null}
                        onClick={() => handleOrderDay(day.date)}
                      >
                        {day.date === today ? "Order today's meals" : 'Order this day'}
                      </button>
                    )}
                  </div>
                  {day.meals.map((meal) => (
                    <MealCard
                      key={meal.mealType}
                      meal={meal}
                      date={day.date}
                      today={today}
                      busy={busy}
                      flash={flash}
                      onSwap={handleSwap}
                      onLock={handleLock}
                      onOrder={handleOrder}
                      onEaten={handleEaten}
                      onDragStart={handleDragStart}
                      onDrop={handleDrop}
                    />
                  ))}
                </div>
              );
            })}
          </div>

          <section className="user-info-card" aria-label="Calories this week">
            <h2>Calories this week</h2>
            <WeeklyCaloriesChart days={plan.days} />
          </section>
        </>
      )}
    </div>
  );
};

export default MealPlanner;
