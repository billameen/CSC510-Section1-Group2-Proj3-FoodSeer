import React, { useState, useEffect } from 'react';
import { useNavigate } from 'react-router-dom';
import { getCurrentUser, logout, getSafeFoods } from '../services/api';

// "18 for your allergies or diet, 2 out of stock": only the reasons that hid something.
const hiddenSummary = (menu) =>
  [
    [menu.hiddenForAllergens, 'for your allergies or diet'],
    [menu.hiddenOutOfStock, 'out of stock'],
    [menu.hiddenOverBudget, 'over your budget'],
  ]
    .filter(([count]) => count > 0)
    .map(([count, reason]) => `${count} ${reason}`)
    .join(', ');

const Recommendations = () => {
  const [user, setUser] = useState(null);
  // GET /api/foods/safe: the server applies the saved allergies, diet, budget
  // and stock with the same check as the AI assistant, and says how many
  // dishes it hid for each reason. This page only shows the result.
  const [menu, setMenu] = useState(null);
  const [loading, setLoading] = useState(true);
  const navigate = useNavigate();

  useEffect(() => {
    const fetchData = async () => {
      try {
        const userData = await getCurrentUser();
        setUser(userData);

        setMenu(await getSafeFoods());
      } catch (error) {
        console.error('Error fetching data:', error);
        navigate('/');
      } finally {
        setLoading(false);
      }
    };

    fetchData();
  }, [navigate]);

  const handleLogout = () => {
    logout();
    navigate('/');
  };

  const handleUpdatePreferences = () => {
    navigate('/preferences');
  };

  const handleBrowseInventory = () => {
    navigate('/inventory');
  };

  const handleViewOrders = () => {
    navigate('/orders');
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

  const shownFoods = menu?.foods || [];
  const hidden = menu ? hiddenSummary(menu) : '';

  if (loading) {
    return (
      <div className="recommendations-container">
        <div className="loading">Loading...</div>
      </div>
    );
  }

  return (
    <div className="recommendations-container">
      <div className="recommendations-header">
        <h1 className="recommendations-title">🍽️ FoodSeer Recommendations</h1>
        <div className="header-actions">
          <button className="nav-button" onClick={handleBrowseInventory}>
            Browse All Foods
          </button>
          <button className="nav-button" onClick={handleViewOrders}>
            My Orders
          </button>
          <button className="logout-button" onClick={handleLogout}>
            Logout
          </button>
        </div>
      </div>

      <div className="user-info-card">
        <h2>Welcome, {user?.username}!</h2>
        <div className="preferences-summary">
          <div className="preference-item">
            <span className="preference-label">💰 Budget:</span>
            <span className="preference-value">{user?.costPreference || 'Not set'}</span>
          </div>
          <div className="preference-item">
            <span className="preference-label">🥗 Dietary Restrictions:</span>
            <span className="preference-value">{user?.dietaryRestrictions || 'None'}</span>
          </div>
        </div>
        <button className="update-preferences-button" onClick={handleUpdatePreferences}>
          Update Preferences
        </button>
      </div>

      <div className="recommendations-content">
        <h2>Your Personalized Recommendations</h2>
        {shownFoods.length === 0 ? (
          <div className="no-recommendations">
            <p>No foods match your current preferences.</p>
            <p>Try adjusting your budget or dietary restrictions, or browse all available foods.</p>
          </div>
        ) : (
          <div className="recommendations-grid">
            {shownFoods.map((food) => (
              <div key={food.id} className="recommendation-card">
                <div className="recommendation-icon">🍽️</div>
                <h3>{food.foodName}</h3>

                {/* --- RATING DISPLAY --- */}
                <div className="food-rating" style={{ margin: '8px 0', fontSize: '0.9rem' }}>
                  {food.rating > 0 ? (
                    <div
                      style={{
                        display: 'flex',
                        alignItems: 'center',
                        justifyContent: 'center',
                        gap: '5px',
                      }}
                    >
                      {renderStars(food.rating)}
                      <strong style={{ color: '#333' }}>{food.rating.toFixed(1)}</strong>
                      <span style={{ color: '#777', fontSize: '0.9em' }}>
                        ({food.numberOfRatings})
                      </span>
                    </div>
                  ) : (
                    <span style={{ color: '#999', fontStyle: 'italic' }}>No ratings yet</span>
                  )}
                </div>
                {/* ---------------------- */}

                <div className="food-details">
                  <p>
                    <strong>Price:</strong> ${food.price}
                  </p>
                  <p>
                    <strong>Available:</strong>{' '}
                    {food.amount > 0 ? `${food.amount} units` : 'Out of stock'}
                  </p>
                  {food.allergies && food.allergies.length > 0 && (
                    <p>
                      <strong>Allergies:</strong> {food.allergies.join(', ')}
                    </p>
                  )}
                </div>
                <div className="recommendation-match">
                  {food.amount > 0 ? '✓ Available' : '✗ Out of Stock'}
                </div>
              </div>
            ))}
          </div>
        )}
      </div>

      <div className="recommendations-footer">
        <p>
          Recommendations are based on your cost preference ({user?.costPreference || 'not set'})
          and dietary restrictions ({user?.dietaryRestrictions || 'none'}).
        </p>
        <p>
          Showing {shownFoods.length} of {menu?.menuSize ?? 0} dishes on the menu.
        </p>
        {hidden && <p className="hidden-summary">Hidden: {hidden}.</p>}
      </div>
    </div>
  );
};

export default Recommendations;
