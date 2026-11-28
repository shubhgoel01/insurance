import { useEffect, useRef, useState } from 'react'
import { Link, matchPath, NavLink, Outlet, useLocation } from 'react-router'
import { useAuth } from '../auth/context.js'
import BrandLogo from '../components/BrandLogo.jsx'
import Icon from '../components/Icon.jsx'
import ProfileMenu from './ProfileMenu.jsx'
import SiteFooter from './SiteFooter.jsx'

export default function AppLayout({ pages }) {
  const { signOut } = useAuth()
  const { key, pathname } = useLocation()
  const [navigationKey, setNavigationKey] = useState(null)
  const navigation = useRef(null)
  const trigger = useRef(null)
  const main = useRef(null)
  const previousPath = useRef(pathname)
  const navigationOpen = navigationKey === key
  const currentPage = matchPath('/policies/register', pathname)
    ? 'Register policy'
    : pages.find(({ path }) => matchPath({ path, end: false }, pathname))?.title
  const groups = [...new Set(pages.map(page => page.group))]

  useEffect(() => {
    if (navigationOpen) {
      const link = navigation.current?.querySelector('[aria-current="page"]')
        ?? navigation.current?.querySelector('a')
      link?.focus()
    }
  }, [navigationOpen])

  useEffect(() => {
    if (previousPath.current !== pathname) {
      previousPath.current = pathname
      main.current?.focus()
    }
  }, [pathname])

  function closeNavigationWithEscape(event) {
    if (navigationOpen && event.key === 'Escape') {
      setNavigationKey(null)
      trigger.current?.focus()
    }
  }

  return (
    <div className="portal" onKeyDown={closeNavigationWithEscape}>
      <a className="skip-link" href="#main-content">Skip to content</a>
      <header className="portal-header">
        <div className="portal-header-start">
          <button
            className="navigation-toggle"
            type="button"
            ref={trigger}
            aria-label={navigationOpen ? 'Close navigation' : 'Open navigation'}
            aria-controls="main-navigation"
            aria-expanded={navigationOpen}
            onClick={() => setNavigationKey(navigationOpen ? null : key)}
          >
            <Icon name={navigationOpen ? 'close' : 'menu'} />
          </button>
          <Link to="/dashboard" className="portal-mobile-brand" onClick={() => setNavigationKey(null)}>
            <BrandLogo />
          </Link>
          <span className="portal-location">{currentPage}</span>
        </div>
        <ProfileMenu signOut={signOut} />
      </header>
      <aside className={navigationOpen ? 'sidebar sidebar--open' : 'sidebar'}>
        <Link to="/dashboard" className="sidebar-brand"><BrandLogo /></Link>
        <nav id="main-navigation" aria-label="Main navigation" ref={navigation}>
          {groups.map(group => (
            <div className="sidebar-group" key={group}>
              <p className="sidebar-group-label">{group}</p>
              {pages.filter(page => page.group === group).map(({ path, title, icon }) => (
                <NavLink key={path} to={path} className="nav-link" end onClick={event => {
                  if (navigationOpen) {
                    setNavigationKey(null)
                    if (event.currentTarget.getAttribute('aria-current') === 'page') main.current?.focus()
                  }
                }}>
                  <Icon name={icon} />
                  {title}
                </NavLink>
              ))}
            </div>
          ))}
        </nav>
      </aside>
      <main className="portal-content" id="main-content" ref={main} tabIndex={-1}>
        <div className="portal-content-inner"><Outlet /></div>
      </main>
      <SiteFooter />
    </div>
  )
}
