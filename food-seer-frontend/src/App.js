import React from 'react';
import { BrowserRouter as Router, Routes, Route, Navigate } from 'react-router-dom';
import Login from './pages/Login';
import Register from './pages/Register';
import Preferences from './pages/Preferences';
import Recommendations from './pages/Recommendations';
import Inventory from './pages/Inventory';
import CreateOrder from './pages/CreateOrder';
import Orders from './pages/Orders';
import OrderManagement from './pages/OrderManagement';
import InventoryManagement from './pages/InventoryManagement';
import UserManagement from './pages/UserManagement';
import Chatbot from './pages/Chatbot';
import Quiz from './pages/Quiz';
import PersonalDiet from './pages/PersonalDiet';
import MealPlanner from './pages/MealPlanner';
// the new per-day calorie-consumption history page, linked from Personal Diet's "History" button
import CalorieHistory from './pages/CalorieHistory';
import RoleRoute from './components/RoleRoute';
import Dashboard from './pages/Dashboard';
import CommandCenter from './pages/CommandCenter';
import Navigation from './components/Navigation';
import DriverDashboard from './pages/DriverDashboard';
import AllergyIncidents from './pages/AllergyIncidents';
import SafetyNotices from './pages/SafetyNotices';
import { isAuthenticated } from './services/api';
import { LiveUpdatesProvider } from './live/LiveUpdates';

// Protected Route component
const ProtectedRoute = ({ children }) => {
  return isAuthenticated() ? children : <Navigate to="/" />;
};

// Layout component that includes navigation for authenticated pages
const AppLayout = ({ children }) => {
  return (
    <div className="app-layout">
      <Navigation />
      <div className="app-content">{children}</div>
    </div>
  );
};

function App() {
  return (
    <Router>
      {/* One live-update stream per tab, shared by every page (M6). */}
      <LiveUpdatesProvider>
        <div className="App">
          <Routes>
            {/* Public routes */}
            <Route path="/" element={<Login />} />
            {/* request() in services/api.js sends an expired session here */}
            <Route path="/login" element={<Login />} />
            <Route path="/register" element={<Register />} />

            {/* Protected routes with navigation */}
            <Route
              path="/preferences"
              element={
                <ProtectedRoute>
                  <Preferences />
                </ProtectedRoute>
              }
            />
            <Route
              path="/chatbot"
              element={
                <ProtectedRoute>
                  <AppLayout>
                    <Chatbot />
                  </AppLayout>
                </ProtectedRoute>
              }
            />
            <Route
              path="/quiz"
              element={
                <ProtectedRoute>
                  <AppLayout>
                    <Quiz />
                  </AppLayout>
                </ProtectedRoute>
              }
            />
            <Route
              path="/recommendations"
              element={
                <ProtectedRoute>
                  <AppLayout>
                    <Recommendations />
                  </AppLayout>
                </ProtectedRoute>
              }
            />
            <Route
              path="/personal-diet"
              element={
                <ProtectedRoute>
                  <AppLayout>
                    <PersonalDiet />
                  </AppLayout>
                </ProtectedRoute>
              }
            />
            {/* Weekly meal planner (Milestone 7): customers only, linked from Personal Diet */}
            <Route
              path="/meal-planner"
              element={
                <RoleRoute roles={['ROLE_CUSTOMER']}>
                  <AppLayout>
                    <MealPlanner />
                  </AppLayout>
                </RoleRoute>
              }
            />
            {/* Calorie history: per-day consumption, linked from Personal Diet's "History" button */}
            <Route
              path="/calorie-history"
              element={
                <ProtectedRoute>
                  <AppLayout>
                    <CalorieHistory />
                  </AppLayout>
                </ProtectedRoute>
              }
            />
            <Route
              path="/inventory-dashboard"
              element={
                <RoleRoute roles={['ROLE_ADMIN']}>
                  <AppLayout>
                    <Dashboard />
                  </AppLayout>
                </RoleRoute>
              }
            />

            <Route
              path="/inventory"
              element={
                <ProtectedRoute>
                  <AppLayout>
                    <Inventory />
                  </AppLayout>
                </ProtectedRoute>
              }
            />
            <Route
              path="/create-order"
              element={
                <ProtectedRoute>
                  <AppLayout>
                    <CreateOrder />
                  </AppLayout>
                </ProtectedRoute>
              }
            />
            <Route
              path="/orders"
              element={
                <ProtectedRoute>
                  <AppLayout>
                    <Orders />
                  </AppLayout>
                </ProtectedRoute>
              }
            />
            {/* Admin-only Order report (the static dashboard) */}
            <Route
              path="/order-dashboard"
              element={
                <RoleRoute roles={['ROLE_ADMIN']}>
                  <AppLayout>
                    <Dashboard type="orders" />
                  </AppLayout>
                </RoleRoute>
              }
            />

            {/* Staff & Admin routes */}
            {/* Kitchen Command Center (M8): live wall-screen board */}
            <Route
              path="/command-center"
              element={
                <RoleRoute roles={['ROLE_STAFF', 'ROLE_ADMIN']}>
                  <AppLayout>
                    <CommandCenter />
                  </AppLayout>
                </RoleRoute>
              }
            />
            <Route
              path="/order-management"
              element={
                <RoleRoute roles={['ROLE_STAFF', 'ROLE_ADMIN']}>
                  <AppLayout>
                    <OrderManagement />
                  </AppLayout>
                </RoleRoute>
              }
            />
            <Route
              path="/inventory-management"
              element={
                <RoleRoute roles={['ROLE_STAFF', 'ROLE_ADMIN']}>
                  <AppLayout>
                    <InventoryManagement />
                  </AppLayout>
                </RoleRoute>
              }
            />

            {/* Admin-only routes */}
            <Route
              path="/users"
              element={
                <RoleRoute roles={['ROLE_ADMIN']}>
                  <AppLayout>
                    <UserManagement />
                  </AppLayout>
                </RoleRoute>
              }
            />

            <Route
              path="/driver-dashboard"
              element={
                <RoleRoute roles={['ROLE_DRIVER']}>
                  <AppLayout>
                    <DriverDashboard />
                  </AppLayout>
                </RoleRoute>
              }
            />

            {/* Allergy trace-back: staff incident page and customer notices */}
            <Route
              path="/allergy-incidents"
              element={
                <ProtectedRoute>
                  <AppLayout>
                    <AllergyIncidents />
                  </AppLayout>
                </ProtectedRoute>
              }
            />
            <Route
              path="/notices"
              element={
                <ProtectedRoute>
                  <AppLayout>
                    <SafetyNotices />
                  </AppLayout>
                </ProtectedRoute>
              }
            />

            {/* Catch all - redirect to login */}
            <Route path="*" element={<Navigate to="/" />} />
          </Routes>
        </div>
      </LiveUpdatesProvider>
    </Router>
  );
}

export default App;
