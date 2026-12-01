import React, { useState, useEffect } from 'react';

// The backend's budget tiers (BudgetTier.java): budget allows dishes up to
// $10, moderate up to $20, and premium and no-limit any price. The server
// applies them (GET /api/foods/safe); these are only the labels.
export const BUDGET_OPTIONS = [
  { value: 'budget', label: 'Budget ($0-$10)', description: 'Most affordable options' },
  { value: 'moderate', label: 'Moderate ($0-$20)', description: 'Budget + mid-range options' },
  { value: 'premium', label: 'Premium (any price)', description: 'All options including high-end' },
  { value: 'no-limit', label: 'No Limit', description: 'Show me everything' }
];

// The label for a saved tier; nothing saved means no limit.
export const budgetLabel = (value) =>
  BUDGET_OPTIONS.find((option) => option.value === value)?.label || 'No Limit';

const BudgetQuestion = ({ budget, onUpdate, onNext, onPrevious, canGoNext }) => {
  const [selectedBudget, setSelectedBudget] = useState(budget);

  // Sync with the prop once the parent's async preferences fetch resolves
  // (on mount, budget is '' until that fetch completes).
  useEffect(() => {
    setSelectedBudget(budget);
  }, [budget]);

  const handleBudgetChange = (value) => {
    setSelectedBudget(value);
    onUpdate('budget', value);
  };

  const handleNext = () => {
    if (canGoNext) {
      onNext();
    }
  };

  return (
    <div className="quiz-container">
      <div className="icon-container">
        <div className="icon-dollar">$</div>
      </div>
      
      <h1 className="question-title">How much are you willing to spend per meal?</h1>
      
      <div className="options-container">
        {BUDGET_OPTIONS.map((option) => (
          <div
            key={option.value}
            className={`option-card ${selectedBudget === option.value ? 'selected' : ''}`}
            onClick={() => handleBudgetChange(option.value)}
          >
            <div className={`radio-button ${selectedBudget === option.value ? 'selected' : ''}`}></div>
            <div className="option-text">
              <div className="option-label">{option.label}</div>
              <div className="option-description">{option.description}</div>
            </div>
          </div>
        ))}
      </div>
      
      <div className="navigation">
        <button className="previous-button" onClick={onPrevious}>
          <span className="previous-icon">←</span>
          Previous
        </button>
        <button 
          className="next-button" 
          onClick={handleNext}
          disabled={!canGoNext}
        >
          Next
          <span className="next-icon">→</span>
        </button>
      </div>
    </div>
  );
};

export default BudgetQuestion;
