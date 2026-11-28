import { NavLink, Outlet } from 'react-router'
import { useAuth } from '../auth/context.js'

export default function AppLayout({ pages }) {
  const { signOut } = useAuth()

  return (
    <div className="portal">
      <a className="skip-link" href="#main-content">Skip to content</a>
      <aside className="sidebar">
        <NavLink to="/dashboard" className="brand">
          <span className="brand-mark" aria-hidden="true" />
          HealthDekho
        </NavLink>
        <nav aria-label="Main navigation">
          {pages.map(({ path, title }) => (
            <NavLink key={path} to={path} className="nav-link" end>{title}</NavLink>
          ))}
        </nav>
      </aside>
      <div className="portal-main">
        <header className="portal-header">
          <span>Customer portal</span>
          <button className="secondary-button" type="button" onClick={signOut}>Sign out</button>
        </header>
        <main className="portal-content" id="main-content">
          <Outlet />
        </main>
      </div>
    </div>
  )
}
