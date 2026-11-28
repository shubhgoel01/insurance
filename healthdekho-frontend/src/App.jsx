import { BrowserRouter, Navigate, Outlet, Route, Routes } from 'react-router'
import AuthPage from './auth/AuthPage.jsx'
import AuthProvider from './auth/AuthProvider.jsx'
import { useAuth } from './auth/context.js'
import DashboardPage from './dashboard/DashboardPage.jsx'
import HelpPage from './help/HelpPage.jsx'
import AppLayout from './layout/AppLayout.jsx'
import AuthLayout from './layout/AuthLayout.jsx'
import PaymentHistoryPage from './payments/PaymentHistoryPage.jsx'
import PaymentsPage from './payments/PaymentsPage.jsx'
import PolicySearchPage from './policy-search/PolicySearchPage.jsx'
import ProductsPage from './products/ProductsPage.jsx'
import RecommendationsPage from './recommendations/RecommendationsPage.jsx'
import PolicyRegistrationPage from './registration/PolicyRegistrationPage.jsx'
import ProfilePage from './profile/ProfilePage.jsx'
import './App.css'

const pages = [
  { path: '/dashboard', title: 'Dashboard', icon: 'dashboard', group: 'Workspace', Component: DashboardPage },
  { path: '/policy-search', title: 'Policy Search', icon: 'search', group: 'Workspace', Component: PolicySearchPage },
  { path: '/products', title: 'Available Products', icon: 'products', group: 'Coverage', Component: ProductsPage },
  { path: '/recommendations', title: 'Recommendations', icon: 'recommendations', group: 'Coverage', Component: RecommendationsPage },
  { path: '/payments', title: 'Premium Payments', icon: 'payments', group: 'Billing', Component: PaymentsPage },
  { path: '/payment-history', title: 'Payment History', icon: 'history', group: 'Billing', Component: PaymentHistoryPage },
  { path: '/profile', title: 'Profile', icon: 'user', group: 'Account', Component: ProfilePage },
  { path: '/help', title: 'Help & Support', icon: 'help', group: 'Account', Component: HelpPage },
]

function AppRoutes() {
  const { accessToken } = useAuth()

  return (
    <Routes>
      <Route element={accessToken ? <Navigate to="/dashboard" replace /> : <AuthLayout><Outlet /></AuthLayout>}>
        <Route path="/login" element={<AuthPage key="login" />} />
        <Route path="/register" element={<AuthPage key="register" isRegistration />} />
      </Route>
      <Route element={accessToken ? <AppLayout pages={pages} /> : <Navigate to="/login" replace />}>
        {pages.map(({ path, Component }) => (
          <Route key={path} path={path} element={<Component />} />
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
