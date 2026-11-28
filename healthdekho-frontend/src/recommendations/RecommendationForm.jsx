import { useState } from 'react'
import Feedback from '../components/Feedback.jsx'
import FormField from '../components/FormField.jsx'
import Icon from '../components/Icon.jsx'
import { maxPreferredTermMonths, recommendationInputs, validateRecommendationInputs } from './recommendationInputs.js'

const calendar = new Intl.DateTimeFormat('en-IN', {
  timeZone: 'Asia/Kolkata', year: 'numeric', month: '2-digit', day: '2-digit',
})

export default function RecommendationForm({ profile, result, onGenerate }) {
  const [dateOverride, setDateOverride] = useState(null)
  const [validation, setValidation] = useState(null)
  const loading = result.status === 'loading'
  const issue = validation ?? (result.status === 'error' ? result : null)
  const errors = issue?.errors ?? {}
  const { year, month, day } = Object.fromEntries(calendar.formatToParts(new Date()).map(({ type, value }) => [type, value]))
  const today = `${year}-${month}-${day}`

  function handleSubmit(event) {
    event.preventDefault()
    if (loading) return
    const inputs = recommendationInputs(new FormData(event.currentTarget))
    const invalid = validateRecommendationInputs(inputs)
    setValidation(invalid)
    if (!invalid) onGenerate(inputs)
  }

  return (
    <section className="recommendation-card" aria-labelledby="recommendation-form-title">
      <div className="recommendation-card-body">
        <header className="recommendation-panel-header">
          <span className="recommendation-panel-icon"><Icon name="recommendations" /></span>
          <div>
            <h2 id="recommendation-form-title">Your preferences</h2>
            <p className="recommendation-hint">Provide one or more details to guide your recommendations.</p>
          </div>
        </header>
        {issue && <Feedback tone="error">{issue.message}</Feedback>}
        {profile.status === 'loading' && <p className="recommendation-profile-status" role="status">Loading your profile date of birth…</p>}
        {profile.status === 'error' && (
          <div className="recommendation-load-error recommendation-profile-status">
            <p role="alert">{profile.message} Enter your date of birth or use another preference.</p>
            <button type="button" className="secondary-button" onClick={profile.retry}>Retry profile</button>
          </div>
        )}
        <form onSubmit={handleSubmit} onChange={() => setValidation(null)} aria-busy={loading}>
          <fieldset className="recommendation-fields" disabled={loading}>
            <div className="recommendation-preference-fields">
              <FormField
                id="dateOfBirth"
                type="date"
                max={today}
                label="Date of birth"
                value={dateOverride ?? profile.data?.dateOfBirth ?? ''}
                onChange={event => setDateOverride(event.target.value)}
                hint={profile.data?.dateOfBirth && dateOverride == null
                  ? 'From your profile. You can edit this date for this request.'
                  : 'Leave blank to use your profile date.'}
                error={errors.dateOfBirth}
              />
              <FormField
                id="preferredTermMonths"
                type="number"
                min={1}
                max={maxPreferredTermMonths}
                step={1}
                label="Preferred term (months)"
                placeholder="Enter months"
                error={errors.preferredTermMonths}
              />
              <FormField
                id="preferredInsuranceType"
                label="Insurance type"
                placeholder="e.g. Health"
                error={errors.preferredInsuranceType}
              />
            </div>
            <FormField
              id="insuranceGoals"
              as="textarea"
              rows={3}
              label="Insurance goals and preferences"
              placeholder="e.g. I want coverage for my family within a monthly budget."
              error={errors.insuranceGoals}
            />
            <button type="submit" className="primary-button recommendation-submit">
              <Icon name="recommendations" /> {loading ? 'Generating…' : 'Get recommendations'}
            </button>
          </fieldset>
        </form>
        {loading && <p className="recommendation-profile-status" role="status">Generating your recommendations…</p>}
      </div>
    </section>
  )
}
