export default function FormField({
  id, label, error, hint, action, as: Control = 'input',
  'aria-describedby': describedBy, ...props
}) {
  const description = [describedBy, error && `${id}-error`, hint && `${id}-hint`].filter(Boolean).join(' ')
  const control = (
    <Control
      id={id}
      name={id}
      aria-invalid={error ? true : undefined}
      aria-describedby={description || undefined}
      {...props}
    />
  )

  return (
    <div className="form-field">
      <label htmlFor={id}>{label}</label>
      {action ? <div className="field-control">{control}{action}</div> : control}
      {error && <p className="field-error" id={`${id}-error`} role="alert">{error}</p>}
      {hint && <div className="field-hint" id={`${id}-hint`}>{hint}</div>}
    </div>
  )
}
