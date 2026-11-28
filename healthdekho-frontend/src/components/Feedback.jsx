import Icon from './Icon.jsx'

const icons = { success: 'check-circle', error: 'alert-circle', warning: 'alert-circle' }

export default function Feedback({ tone = 'neutral', children }) {
  return (
    <div className={`notice notice-${tone}`} role={tone === 'error' ? 'alert' : 'status'}>
      {icons[tone] && <span className="notice-icon"><Icon name={icons[tone]} /></span>}
      <div>{children}</div>
    </div>
  )
}
