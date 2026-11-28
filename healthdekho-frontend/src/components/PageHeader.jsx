export default function PageHeader({ id, title, description, actions }) {
  return (
    <header className="shared-page-header">
      <div>
        <h1 id={id}>{title}</h1>
        {description && <p>{description}</p>}
      </div>
      {actions}
    </header>
  )
}
