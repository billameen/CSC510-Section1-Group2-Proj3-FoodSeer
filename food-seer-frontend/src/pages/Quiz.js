import React, { useState, useEffect } from 'react';
import { useNavigate } from 'react-router-dom';
import { getCurrentUser, getSafeFoods } from '../services/api';
import { budgetLabel } from '../components/BudgetQuestion';
import '../index.css';

const Quiz = () => {
  const navigate = useNavigate();
  const [currentQuestion, setCurrentQuestion] = useState(0);
  const [answers, setAnswers] = useState({});
  const [recommendations, setRecommendations] = useState([]);
  const [isComplete, setIsComplete] = useState(false);
  // GET /api/foods/safe: the dishes this customer may be offered, and why the rest were hidden
  const [safeMenu, setSafeMenu] = useState(null);
  const [availableFoods, setAvailableFoods] = useState([]);
  const [currentUserId, setCurrentUserId] = useState(null);
  const [stateLoaded, setStateLoaded] = useState(false);

  const questions = [
    {
      id: 'category',
      question: 'What type of food are you looking for?',
      options: [
        { value: 'beverage', label: '☕ Beverage' },
        { value: 'sweet', label: '🍰 Sweet/Dessert' },
        { value: 'savory', label: '🍔 Savory/Meal' },
        { value: 'snack', label: '🥨 Snack' },
      ],
    },
    {
      id: 'filling',
      question: 'How filling should it be?',
      options: [
        { value: 'light', label: 'Light/Small' },
        { value: 'medium', label: 'Medium' },
        { value: 'heavy', label: 'Heavy/Full Meal' },
      ],
    },
    {
      id: 'temperature',
      question: 'What temperature do you prefer?',
      options: [
        { value: 'hot', label: '🔥 Hot' },
        { value: 'cold', label: '❄️ Cold' },
        { value: 'room', label: '🌡️ Room Temperature' },
      ],
    },
    {
      id: 'timeOfDay',
      question: 'When are you planning to eat this?',
      options: [
        { value: 'breakfast', label: '🌅 Breakfast' },
        { value: 'lunch', label: '☀️ Lunch' },
        { value: 'dinner', label: '🌙 Dinner' },
        { value: 'anytime', label: '⏰ Anytime/Snack' },
      ],
    },
    {
      id: 'flavor',
      question: 'What flavor profile appeals to you?',
      options: [
        { value: 'rich', label: 'Rich/Indulgent' },
        { value: 'fresh', label: 'Fresh/Light' },
        { value: 'savory', label: 'Savory/Umami' },
        { value: 'sweet', label: 'Sweet' },
      ],
    },
  ];

  // Load state from localStorage
  const loadState = (userId) => {
    if (!userId) return null;

    try {
      const saved = localStorage.getItem(`quizState_${userId}`);
      if (saved) {
        const parsed = JSON.parse(saved);
        return {
          currentQuestion: parsed.currentQuestion || 0,
          answers: parsed.answers || {},
          recommendations: parsed.recommendations || [],
          isComplete: parsed.isComplete || false,
        };
      }
    } catch (error) {
      console.error('Error loading quiz state:', error);
    }
    return null;
  };

  useEffect(() => {
    const loadUserData = async () => {
      try {
        const user = await getCurrentUser();
        setCurrentUserId(user.id);

        // The server applies the saved allergies and diet, the budget tier and
        // stock, with the same check as the AI assistant. The quiz only ranks
        // what it sends back, so it has no allergy check of its own.
        const menu = await getSafeFoods();
        setSafeMenu(menu);
        setAvailableFoods(menu.foods);

        // Load user-specific quiz state
        const savedState = loadState(user.id);
        if (savedState) {
          setCurrentQuestion(savedState.currentQuestion);
          setAnswers(savedState.answers);
          // Saved results can predate a change to the customer's allergies or
          // budget, so keep only dishes the server still lists, with today's
          // price and stock.
          const stillSafe = new Map(menu.foods.map((food) => [food.id, food]));
          setRecommendations(
            savedState.recommendations.map((saved) => stillSafe.get(saved.id)).filter(Boolean),
          );
          setIsComplete(savedState.isComplete);
        }
        setStateLoaded(true);
      } catch (error) {
        console.error('Error loading user data:', error);
        navigate('/');
      }
    };

    loadUserData();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [navigate]);

  // Save state to localStorage whenever it changes
  useEffect(() => {
    if (!currentUserId || !stateLoaded) return;

    const state = {
      currentQuestion,
      answers,
      recommendations,
      isComplete,
    };
    localStorage.setItem(`quizState_${currentUserId}`, JSON.stringify(state));
  }, [currentQuestion, answers, recommendations, isComplete, currentUserId, stateLoaded]);

  const handleAnswer = (value) => {
    const newAnswers = { ...answers, [questions[currentQuestion].id]: value };
    setAnswers(newAnswers);

    if (currentQuestion < questions.length - 1) {
      setCurrentQuestion(currentQuestion + 1);
    } else {
      // Quiz complete, generate recommendations
      generateRecommendations(newAnswers);
    }
  };

  const generateRecommendations = (userAnswers) => {
    // availableFoods is already safe: the server left out everything else.
    const scored = availableFoods.map((food) => {
      let score = 0;
      const foodName = food.foodName.toLowerCase();

      // Category matching
      if (
        userAnswers.category === 'beverage' &&
        (foodName.includes('coffee') ||
          foodName.includes('juice') ||
          foodName.includes('tea') ||
          foodName.includes('smoothie'))
      ) {
        score += 3;
      } else if (
        userAnswers.category === 'sweet' &&
        (foodName.includes('cake') ||
          foodName.includes('yogurt') ||
          foodName.includes('cream') ||
          foodName.includes('cookie'))
      ) {
        score += 3;
      } else if (
        userAnswers.category === 'savory' &&
        (foodName.includes('sandwich') ||
          foodName.includes('steak') ||
          foodName.includes('pasta') ||
          foodName.includes('pizza') ||
          foodName.includes('sushi') ||
          foodName.includes('burrito') ||
          foodName.includes('soup'))
      ) {
        score += 3;
      } else if (
        userAnswers.category === 'snack' &&
        (foodName.includes('chips') ||
          foodName.includes('pretzel') ||
          foodName.includes('trail mix') ||
          foodName.includes('bar'))
      ) {
        score += 3;
      }

      // Filling level matching
      if (
        userAnswers.filling === 'light' &&
        (foodName.includes('salad') ||
          foodName.includes('yogurt') ||
          foodName.includes('juice') ||
          foodName.includes('fruit'))
      ) {
        score += 2;
      } else if (
        userAnswers.filling === 'heavy' &&
        (foodName.includes('steak') ||
          foodName.includes('pizza') ||
          foodName.includes('burrito') ||
          foodName.includes('pasta') ||
          foodName.includes('burger'))
      ) {
        score += 2;
      } else if (userAnswers.filling === 'medium') {
        score += 1; // Most foods are medium
      }

      // Temperature matching
      if (
        userAnswers.temperature === 'hot' &&
        (foodName.includes('coffee') ||
          foodName.includes('soup') ||
          foodName.includes('tea') ||
          foodName.includes('steak') ||
          foodName.includes('pizza'))
      ) {
        score += 2;
      } else if (
        userAnswers.temperature === 'cold' &&
        (foodName.includes('cream') ||
          foodName.includes('juice') ||
          foodName.includes('salad') ||
          foodName.includes('sushi') ||
          foodName.includes('smoothie'))
      ) {
        score += 2;
      } else if (
        userAnswers.temperature === 'room' &&
        (foodName.includes('sandwich') ||
          foodName.includes('chips') ||
          foodName.includes('pretzel'))
      ) {
        score += 2;
      }

      // Time of day matching
      if (
        userAnswers.timeOfDay === 'breakfast' &&
        (foodName.includes('coffee') ||
          foodName.includes('yogurt') ||
          foodName.includes('muffin') ||
          foodName.includes('bagel'))
      ) {
        score += 2;
      } else if (
        userAnswers.timeOfDay === 'lunch' &&
        (foodName.includes('sandwich') || foodName.includes('salad') || foodName.includes('soup'))
      ) {
        score += 2;
      } else if (
        userAnswers.timeOfDay === 'dinner' &&
        (foodName.includes('steak') ||
          foodName.includes('pasta') ||
          foodName.includes('pizza') ||
          foodName.includes('sushi'))
      ) {
        score += 2;
      } else if (userAnswers.timeOfDay === 'anytime') {
        score += 1; // Snacks work anytime
      }

      // Flavor profile matching
      if (
        userAnswers.flavor === 'rich' &&
        (foodName.includes('cake') ||
          foodName.includes('steak') ||
          foodName.includes('cream') ||
          foodName.includes('chocolate') ||
          foodName.includes('cheese'))
      ) {
        score += 2;
      } else if (
        userAnswers.flavor === 'fresh' &&
        (foodName.includes('salad') ||
          foodName.includes('fruit') ||
          foodName.includes('juice') ||
          foodName.includes('smoothie') ||
          foodName.includes('sushi'))
      ) {
        score += 2;
      } else if (
        userAnswers.flavor === 'savory' &&
        (foodName.includes('steak') ||
          foodName.includes('pizza') ||
          foodName.includes('soup') ||
          foodName.includes('chips'))
      ) {
        score += 2;
      } else if (
        userAnswers.flavor === 'sweet' &&
        (foodName.includes('cake') || foodName.includes('yogurt') || foodName.includes('cookie'))
      ) {
        score += 2;
      }

      return { ...food, score };
    });

    // Sort by score and get top 5
    scored.sort((a, b) => b.score - a.score);
    const top5 = scored.slice(0, 5).filter((food) => food.score > 0);

    if (top5.length === 0) {
      // If no good matches, show any available safe foods
      setRecommendations(availableFoods.slice(0, 5));
    } else {
      setRecommendations(top5);
    }

    setIsComplete(true);
  };

  const handleRestart = () => {
    setCurrentQuestion(0);
    setAnswers({});
    setRecommendations([]);
    setIsComplete(false);

    // Clear user-specific quiz state from localStorage
    if (currentUserId) {
      localStorage.removeItem(`quizState_${currentUserId}`);
    }
  };

  const handleGoBack = () => {
    if (currentQuestion > 0) {
      setCurrentQuestion(currentQuestion - 1);
    }
  };

  const handleOrderFood = (food) => {
    navigate('/create-order', { state: { addToCart: food } });
  };

  // --- HELPER: Dynamic Star Rendering ---
  const renderStars = (rating) => {
    return (
      <span style={{ marginRight: '5px' }}>
        {[1, 2, 3, 4, 5].map((star) => (
          <span
            key={star}
            style={{ color: rating >= star ? '#f1c40f' : '#e0e0e0', fontSize: '1rem' }}
          >
            ★
          </span>
        ))}
      </span>
    );
  };

  if (isComplete) {
    return (
      <div className="quiz-container">
        <div className="quiz-header">
          <h2>📋 Your Personalized Recommendations</h2>
          <p>Based on your preferences and quiz answers</p>
          {safeMenu?.dietaryRestrictions && (
            <div className="allergen-safety-notice">
              ✅ <strong>Allergen-Safe:</strong> All recommendations exclude{' '}
              {safeMenu.dietaryRestrictions}
            </div>
          )}
        </div>

        {recommendations.length > 0 ? (
          <div className="quiz-recommendations">
            {recommendations.map((food, index) => (
              <div key={food.id} className="recommendation-card">
                <div className="recommendation-rank">#{index + 1}</div>
                <h3>{food.foodName}</h3>
                <p className="recommendation-price">${food.price.toFixed(2)}</p>

                {/* --- DYNAMIC RATING DISPLAY --- */}
                <div
                  className="recommendation-rating"
                  style={{ marginBottom: '10px', fontSize: '0.9rem' }}
                >
                  {food.rating > 0 ? (
                    <div style={{ display: 'flex', alignItems: 'center', gap: '5px' }}>
                      {renderStars(food.rating)}
                      <strong style={{ color: '#333' }}>{food.rating.toFixed(1)}</strong>
                      <span style={{ color: '#777', fontSize: '0.9em' }}>
                        ({food.numberOfRatings} reviews)
                      </span>
                    </div>
                  ) : (
                    <span style={{ color: '#999', fontStyle: 'italic' }}>No ratings yet</span>
                  )}
                </div>
                {/* ------------------------------ */}

                <p className="recommendation-stock">In Stock: {food.amount}</p>
                {food.allergies && food.allergies.length > 0 && (
                  <div className="recommendation-allergies">
                    <small>Contains: {food.allergies.join(', ')}</small>
                  </div>
                )}
                <button className="btn-primary" onClick={() => handleOrderFood(food)}>
                  Add to Cart
                </button>
              </div>
            ))}
          </div>
        ) : (
          <div className="no-recommendations">
            <p>😔 No foods match your quiz answers. Try adjusting your preferences!</p>
          </div>
        )}

        <div className="quiz-actions">
          <button className="btn-secondary" onClick={handleRestart}>
            🔄 Take Quiz Again
          </button>
          <button className="btn-link" onClick={() => navigate('/browse-foods')}>
            Browse All Foods
          </button>
        </div>
      </div>
    );
  }

  return (
    <div className="quiz-container">
      <div className="quiz-header">
        <h2>📋 Food Recommendation Quiz</h2>
        <p>Answer {questions.length} quick questions to find your perfect meal!</p>
        <div className="quiz-progress">
          Question {currentQuestion + 1} of {questions.length}
          <div className="progress-bar">
            <div
              className="progress-fill"
              style={{ width: `${((currentQuestion + 1) / questions.length) * 100}%` }}
            ></div>
          </div>
        </div>
      </div>

      <div className="quiz-question">
        <h3>{questions[currentQuestion].question}</h3>
        <div className="quiz-options">
          {questions[currentQuestion].options.map((option) => (
            <button
              key={option.value}
              className="quiz-option-btn"
              onClick={() => handleAnswer(option.value)}
            >
              {option.label}
            </button>
          ))}
        </div>
      </div>

      {currentQuestion > 0 && (
        <div className="quiz-actions">
          <button className="btn-secondary" onClick={handleGoBack}>
            ← Back
          </button>
        </div>
      )}

      <div className="quiz-footer">
        <div className="quiz-info-box">
          <div className="quiz-info-item">
            💰 <strong>Budget:</strong> {budgetLabel(safeMenu?.costPreference)}
          </div>
          {safeMenu?.dietaryRestrictions && (
            <div className="quiz-info-item allergen-info">
              ✅ <strong>Safe from:</strong> {safeMenu.dietaryRestrictions}
              {safeMenu.hiddenForAllergens > 0 && ` (${safeMenu.hiddenForAllergens} dishes hidden)`}
            </div>
          )}
          {availableFoods.length > 0 && (
            <div className="quiz-info-item">
              🍽️ <strong>Available options:</strong> {availableFoods.length} safe foods in stock
            </div>
          )}
        </div>
      </div>
    </div>
  );
};

export default Quiz;
