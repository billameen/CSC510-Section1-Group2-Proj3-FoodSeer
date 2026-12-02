import React from 'react';
import {
  canChange,
  canDropOn,
  canOrder,
  mealLabel,
  slotKey,
  titleCase,
  weekdayLong,
} from './planUtils';

/**
 * One meal in the weekly grid: its dishes with calories, price and allergen
 * badges, and the actions the customer can take on it. Dragging a meal onto
 * another slot asks the server to trade the two; the server checks the rules
 * again, so the browser's checks are only there to keep the controls honest.
 */
const MealCard = ({
  meal,
  date,
  today,
  busy,
  flash,
  onSwap,
  onLock,
  onOrder,
  onEaten,
  onDragStart,
  onDrop,
}) => {
  const key = slotKey(date, meal.mealType);
  const changeable = canChange(meal, date, today);
  const droppable = canDropOn(meal, date, today);
  const working = busy === key;
  const label = `${weekdayLong(date)} ${mealLabel(meal.mealType).toLowerCase()}`;

  const classes = ['mp-meal'];
  if (meal.skipped) classes.push('mp-meal--skipped');
  if (meal.locked) classes.push('mp-meal--locked');
  if (meal.orderId != null) classes.push('mp-meal--ordered');
  if (meal.eaten) classes.push('mp-meal--eaten');
  if (working) classes.push('mp-meal--working');
  if (flash === key) classes.push('mp-meal--swapped');

  return (
    <div
      className={classes.join(' ')}
      data-testid={`meal-${key}`}
      aria-label={label}
      draggable={changeable}
      onDragStart={changeable ? (e) => onDragStart(e, date, meal.mealType) : undefined}
      onDragOver={droppable ? (e) => e.preventDefault() : undefined}
      onDrop={droppable ? (e) => onDrop(e, date, meal.mealType) : undefined}
    >
      <div className="mp-meal-head">
        <span className="mp-meal-type">{mealLabel(meal.mealType)}</span>
        {meal.dishes.length > 0 && (
          <button
            type="button"
            className={`mp-icon-button ${meal.locked ? 'mp-pinned' : ''}`}
            aria-pressed={meal.locked}
            aria-label={meal.locked ? `Unlock ${label}` : `Lock ${label}`}
            title={meal.locked ? 'Locked: replanning keeps this meal' : 'Lock this meal'}
            disabled={busy != null || meal.orderId != null || meal.eaten}
            onClick={() => onLock(date, meal.mealType, !meal.locked)}
          >
            📌
          </button>
        )}
      </div>

      {meal.skipped && meal.dishes.length === 0 ? (
        <p className="mp-muted">Skipped</p>
      ) : meal.dishes.length === 0 ? (
        <p className="mp-muted">Nothing safe fits</p>
      ) : (
        <ul className="mp-dishes">
          {meal.dishes.map((dish) => (
            <li key={dish.foodId} className="mp-dish">
              <span className="mp-dish-name">{titleCase(dish.foodName)}</span>
              <span className="mp-dish-meta">
                {dish.calories} kcal · ${dish.price}
              </span>
              {dish.allergens.length > 0 && (
                <span className="mp-badges">
                  {dish.allergens.map((tag) => (
                    <span key={tag} className="mp-badge">
                      {tag.toLowerCase()}
                    </span>
                  ))}
                </span>
              )}
            </li>
          ))}
        </ul>
      )}

      {meal.dishes.length > 0 && (
        <div className="mp-meal-total">
          {meal.calories} kcal · ${meal.price}
        </div>
      )}

      {(meal.orderId != null || meal.eaten) && (
        <div className="mp-chips">
          {meal.orderId != null && <span className="mp-chip">Ordered #{meal.orderId}</span>}
          {meal.eaten && <span className="mp-chip mp-chip--eaten">Eaten ✓</span>}
        </div>
      )}

      <div className="mp-meal-actions">
        {changeable && (
          <button
            type="button"
            className="mp-link"
            disabled={busy != null}
            onClick={() => onSwap(date, meal.mealType)}
          >
            {working ? 'Swapping…' : 'Swap'}
          </button>
        )}
        {canOrder(meal, date, today) && (
          <button
            type="button"
            className="mp-link"
            disabled={busy != null}
            onClick={() => onOrder(date, meal.mealType)}
          >
            Order this meal
          </button>
        )}
        {date === today && meal.dishes.length > 0 && !meal.eaten && (
          <button
            type="button"
            className="mp-link"
            disabled={busy != null}
            onClick={() => onEaten(date, meal.mealType)}
          >
            Mark eaten
          </button>
        )}
      </div>
    </div>
  );
};

export default MealCard;
