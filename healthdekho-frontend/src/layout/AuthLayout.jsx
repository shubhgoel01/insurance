import { Link } from 'react-router'
import familyCover from '../assets/family-cover.jpg'
import BrandLogo from '../components/BrandLogo.jsx'
import SiteFooter from './SiteFooter.jsx'

export default function AuthLayout({ children }) {
  return (
    <div className="auth-layout">
      <a className="skip-link" href="#auth-content">Skip to content</a>
      <header className="auth-header">
        <div className="auth-header-inner">
          <Link to="/login" className="auth-brand"><BrandLogo /></Link>
          <span>Customer portal</span>
        </div>
      </header>
      <main className="auth-page" id="auth-content" tabIndex={-1}>
        <div className="auth-panel">
          <img className="auth-illustration" src={familyCover} alt="" width="1536" height="1024" />
          <div className="auth-panel-copy">
            <p className="auth-panel-title">Health cover.<br /><span>All in one place.</span></p>
            <p className="auth-panel-description">
              Explore plans, manage your policies, and keep track of premium payments.
            </p>
          </div>
        </div>
        <section className="auth-content" aria-labelledby="auth-title">
          {children}
        </section>
      </main>
      <SiteFooter />
    </div>
  )
}
