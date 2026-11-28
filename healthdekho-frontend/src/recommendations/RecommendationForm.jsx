import { useState } from 'react'
import { recommendationInputs } from './recommendationInputs.js'

const calendar = new Intl.DateTimeFormat('en-IN', {
  timeZone: 'Asia/Kolkata', year: 'numeric', month: '2-digit', day: '2-digit',
})

function Field({ label, error, hint, id, as: Control = 'input', ...props }) {
  const describedBy = [hint && `${id}-hint`, error && `${id}-error`].filter(Boolean).join(' ')

  return (
    <div className="form-field">
      <label htmlFor={id}>{label}</label>
      {hint && <p className="recommendation-hint" id={`${id}-hint`}>{hint}</p>}
      <Control
        id={id}
        name={id}
        aria-invalid={error ? true : undefined}
        aria-describedby={describedBy || undefined}
        {...props}
      />
      {error && <p className="field-error" id={`${id}-error`}>{error}</p>}
    </div>
  )
}

export default function RecommendationForm({ result, onGenerate }) {
  const [empty, setEmpty] = useState(false)
  const loading = result.status === 'loading'
  const errors = result.errors ?? {}
  const { year, month, day } = Object.fromEntries(calendar.formatToParts(new Date()).map(({ type, value }) => [type, value]))
  const today = `${year}-${month}-${day}`

  function handleSubmit(event) {
    event.preventDefault()
    const inputs = recommendationInputs(new FormData(event.currentTarget))
    if (!Object.keys(inputs).length) {
      setEmpty(true)
      return
    }
    setEmpty(false)
    onGenerate(inputs)
  }

  return (
    <section className="recommendation-card" aria-labelledby="recommendation-form-title">
      <div className="recommendation-card-body">
        <h2 id="recommendation-form-title">Get recommendations</h2>
        {empty && <p className="notice notice-error" role="alert">Enter at least one field to get recommendations.</p>}
        {!empty && result.status === 'error' && <p className="notice notice-error" role="alert">{result.message}</p>}
        <form onSubmit={handleSubmit} onChange={() => setEmpty(false)} aria-busy={loading}>
          <fieldset className="recommendation-fields" disabled={loading}>
            <Field
              id="dateOfBirth"
              type="date"
              max={today}
              label="Date of birth (optional)"
              hint="Leave blank to use the date of birth in your profile."
              error={errors.dateOfBirth}
            />
            <Field
              id="insuranceGoals"
              as="textarea"
              rows={3}
              label="Insurance goals and preferences (optional)"
              error={errors.insuranceGoals}
            />
            <div className="recommendation-preference-fields">
              <Field
                id="preferredTermMonths"
                type="number"
                min={1}
                max={2147483647}
                step={1}
                label="Preferred term in months (optional)"
                error={errors.preferredTermMonths}
              />
              <Field
                id="preferredInsuranceType"
                label="Preferred insurance type (optional)"
                error={errors.preferredInsuranceType}
              />
            </div>
            <button type="submit" className="primary-button">
              {loading ? 'Generating…' : 'Get recommendations'}
            </button>
          </fieldset>
        </form>
      </div>
    </section>
  )
}

