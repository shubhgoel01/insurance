import Icon from './Icon.jsx'
import PageHeader from './PageHeader.jsx'

export default function FeatureIntro({ className = '', id, title, description, icon, children }) {
  return (
    <div className={`feature-intro ${className}`.trim()}>
      <PageHeader id={id} title={title} description={description} />
      {icon && <span className="feature-intro-icon"><Icon name={icon} /></span>}
      {children}
    </div>
  )
}
