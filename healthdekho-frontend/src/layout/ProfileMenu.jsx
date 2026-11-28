import { useEffect, useId, useRef, useState } from 'react'
import { Link } from 'react-router'
import Icon from '../components/Icon.jsx'

export default function ProfileMenu({ signOut }) {
  const [open, setOpen] = useState(false)
  const menuId = useId()
  const container = useRef(null)
  const trigger = useRef(null)

  useEffect(() => {
    if (!open) return

    function closeOutside(event) {
      if (!container.current?.contains(event.target)) setOpen(false)
    }

    document.addEventListener('pointerdown', closeOutside)
    return () => document.removeEventListener('pointerdown', closeOutside)
  }, [open])

  function closeOnEscape(event) {
    if (open && event.key === 'Escape') {
      event.stopPropagation()
      setOpen(false)
      trigger.current?.focus()
    }
  }

  return (
    <div className="profile-menu" ref={container} onKeyDown={closeOnEscape}
      onBlur={event => {
        if (!event.currentTarget.contains(event.relatedTarget)) setOpen(false)
      }}>
      <button className="profile-trigger" type="button" ref={trigger} aria-expanded={open}
        aria-controls={menuId} onClick={() => setOpen(previous => !previous)}>
        <span className="profile-avatar"><Icon name="user" /></span>
        <span className="profile-trigger-label">Account</span>
        <Icon name="chevron-down" />
      </button>
      <div className="profile-menu-panel" id={menuId} hidden={!open}>
        <Link to="/profile" onClick={() => setOpen(false)}><Icon name="user" /> Profile</Link>
        <button type="button" onClick={signOut}><Icon name="log-out" /> Sign out</button>
      </div>
    </div>
  )
}
