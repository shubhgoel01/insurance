import { BrowserRouter, Navigate, Route, Routes } from 'react-router'
import AuthPage from './auth/AuthPage.jsx'
import AuthProvider from './auth/AuthProvider.jsx'
import { useAuth } from './auth/context.js'
import DashboardPage from './dashboard/DashboardPage.jsx'
import AppLayout from './layout/AppLayout.jsx'
import PaymentHistoryPage from './payments/PaymentHistoryPage.jsx'
import PaymentsPage from './payments/PaymentsPage.jsx'
import RecommendationsPage from './recommendations/RecommendationsPage.jsx'
import PolicyRegistrationPage from './registration/PolicyRegistrationPage.jsx'
import ProfilePage from './profile/ProfilePage.jsx'
import './App.css'

const pages = [
  { path: '/dashboard', title: 'Dashboard', Component: DashboardPage },
  { path: '/recommendations', title: 'Recommendations', Component: RecommendationsPage },
  { path: '/payments', title: 'Payments', Component: PaymentsPage },
  { path: '/payment-history', title: 'Payment History', Component: PaymentHistoryPage },
  { path: '/profile', title: 'Profile', Component: ProfilePage },
]

function AppRoutes() {
  const { accessToken } = useAuth()

  return (
    <Routes>
      <Route path="/login" element={accessToken ? <Navigate to="/dashboard" replace /> : <AuthPage key="login" />} />
      <Route
        path="/register"
        element={accessToken ? <Navigate to="/dashboard" replace /> : <AuthPage key="register" isRegistration />}
      />
      <Route element={accessToken ? <AppLayout pages={pages} /> : <Navigate to="/login" replace />}>
        {pages.map(({ path, title, description, Component }) => (
          <Route
            key={path}
            path={path}
            element={Component ? <Component /> : (
              <section className="page-card" aria-labelledby="page-title">
                <h1 id="page-title">{title}</h1>
                <p>{description}</p>
              </section>
            )}
          />
        ))}
        <Route path="/policies/register" element={<PolicyRegistrationPage />} />
      </Route>
      <Route path="*" element={<Navigate to={accessToken ? '/dashboard' : '/login'} replace />} />
    </Routes>
  )
}

export default function App() {
  return (
    <BrowserRouter>
      <AuthProvider>
        <AppRoutes />
      </AuthProvider>
    </BrowserRouter>
  )
}
