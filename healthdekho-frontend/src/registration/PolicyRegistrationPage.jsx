import { useEffect, useRef, useState } from 'react'
import { Link, useSearchParams } from 'react-router'
import { api } from '../api/client.js'
import { formatDate, formatLabel, formatMoney, formatTerm } from '../utils/insuranceDisplay.js'
import './PolicyRegistrationPage.css'

const uuidPattern = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
const kolkataCalendar = new Intl.DateTimeFormat('en-CA', {
  timeZone: 'Asia/Kolkata',
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
})

function kolkataToday() {
  const { year, month, day } = Object.fromEntries(
    kolkataCalendar.formatToParts(new Date()).map(({ type, value }) => [type, value]),
  )
  return `${year}-${month}-${day}`
}

function Details({ fields }) {
  return (
    <dl className="registration-details">
      {fields.filter(([, value]) => value != null).map(([label, value, format]) => (
        <div key={label}>
          <dt>{label}</dt>
          <dd>{format ? format(value) : value}</dd>
        </div>
      ))}
    </dl>
  )
}

function RegistrationHeader({ confirmed = false }) {
  return (
    <header className="registration-heading">
      <h1>{confirmed ? 'Registration confirmation' : 'Register policy'}</h1>
      <Link to="/dashboard">Back to Dashboard</Link>
    </header>
  )
}

function RegistrationConfirmation({ policy }) {
  return (
    <section className="registration-card" aria-labelledby="registered-policy-title">
      <h2 id="registered-policy-title">Registered policy</h2>
      {policy.message && <p className="notice notice-success" role="status">{policy.message}</p>}
      <Details fields={[
        ['Policy Number', policy.policyNumber],
        ['Policy Name', policy.policyName],
        ['Policy Start Date', policy.startDate, formatDate],
        ['Policy Maturity Date', policy.maturityDate, formatDate],
        ['Premium Frequency', policy.premiumFrequency, formatLabel],
        ['Premium Amount per Installment', policy.premiumAmount, formatMoney],
        ['Total Premium Payable', policy.totalPremiumPayable, formatMoney],
        ['Installment Count', policy.installmentCount],
      ]} />
    </section>
  )
}

function registrationError(error) {
  const { status, data } = error.response ?? {}
  if (typeof data?.message === 'string' && data.message) return data.message
  if (status === 403) return 'You do not have access to register this policy.'
  if (status === 404) return 'The selected product or customer profile is unavailable.'
  if (status === 409) return 'This policy could not be registered because its availability changed or a conflict occurred.'
  if (!error.response && error.request) return 'Could not confirm registration. Check My Policies before trying again.'
  return 'Could not register this policy. Please try again.'
}

function RegistrationFlow({ productId }) {
  const [details, setDetails] = useState({ status: 'loading' })
  const [attempt, setAttempt] = useState(0)
  const [startDate, setStartDate] = useState(kolkataToday)
  const [submission, setSubmission] = useState({ status: 'idle' })
  const pending = useRef(null)

  useEffect(() => {
    const controller = new AbortController()
    const config = { signal: controller.signal }

    Promise.allSettled([
      api.get('/api/customers/me', config),
      api.get('/api/products/available', config),
    ]).then(([profile, catalog]) => {
      if (controller.signal.aborted) return
      if (profile.status === 'rejected') {
        setDetails({ status: 'error', message: 'Could not load your customer profile.' })
        return
      }
      if (catalog.status === 'rejected' || !Array.isArray(catalog.value.data)) {
        setDetails({ status: 'error', message: 'Could not load available products.' })
        return
      }

      const product = catalog.value.data.find(item => item.productId === productId)
      setDetails(product
        ? { status: 'ready', profile: profile.value.data, product }
        : { status: 'unavailable' })
    })

    return () => controller.abort()
  }, [productId, attempt])

  useEffect(() => () => pending.current?.abort(), [])

  function reloadDetails() {
    setDetails({ status: 'loading' })
    setAttempt(previous => previous + 1)
  }

  async function submit(event) {
    event.preventDefault()
    if (pending.current || details.status !== 'ready') return

    const controller = new AbortController()
    pending.current = controller
    setSubmission({ status: 'submitting' })

    try {
      const { data } = await api.post('/api/policies', {
        productId: details.product.productId,
        startDate,
      }, { signal: controller.signal })
      if (!controller.signal.aborted) setSubmission({ status: 'success', data })
    } catch (error) {
      if (controller.signal.aborted) return
      setSubmission({ status: 'error', message: registrationError(error) })
      if ([404, 409].includes(error.response?.status)) reloadDetails()
    } finally {
      pending.current = null
    }
  }

  const confirmed = submission.status === 'success'
  const submitting = submission.status === 'submitting'

  return (
    <div className="policy-registration">
      <RegistrationHeader confirmed={confirmed} />
      {confirmed ? <RegistrationConfirmation policy={submission.data} /> : (
        <>
          {submission.status === 'error' && <p className="notice notice-error registration-alert" role="alert">{submission.message}</p>}
          {details.status === 'loading' && <p className="registration-card" role="status">Loading your profile and selected product…</p>}
          {details.status === 'error' && (
            <div className="registration-card registration-load-error">
              <p role="alert">{details.message}</p>
              <button type="button" className="secondary-button" onClick={reloadDetails}>Try again</button>
            </div>
          )}
          {details.status === 'unavailable' && (
            <p className="registration-card" role="alert">
              This product is unavailable for registration. Return to the Dashboard to choose an available product.
            </p>
          )}
          {details.status === 'ready' && (
            <>
              <div className="registration-overview">
                <section className="registration-card" aria-labelledby="customer-information-title">
                  <h2 id="customer-information-title">Customer information</h2>
                  <Details fields={[
                    ['Customer Name', details.profile.fullName],
                    ['Date of Birth', details.profile.dateOfBirth, formatDate],
                    ['Email', details.profile.email],
                    ['Phone', details.profile.phone || 'Unavailable'],
                  ]} />
                </section>
                <section className="registration-card" aria-labelledby="selected-product-title">
                  <h2 id="selected-product-title">Selected product</h2>
                  <Details fields={[
                    ['Product Code', details.product.productCode],
                    ['Policy Name', details.product.policyName],
                    ['Policy Type', details.product.policyType, formatLabel],
                    ['Policy Term', details.product.termMonths, formatTerm],
                    ['Sum Insured', details.product.sumInsured, formatMoney],
                    ['Premium Frequency', details.product.premiumFrequency, formatLabel],
                    ['Premium Amount per Installment', details.product.premiumAmount, formatMoney],
                  ]} />
                </section>
              </div>
              <section className="registration-card" aria-labelledby="registration-start-title">
                <h2 id="registration-start-title">Policy start date</h2>
                <form onSubmit={submit} aria-busy={submitting}>
                  <fieldset className="registration-fields" disabled={submitting}>
                    <div className="form-field">
                      <label htmlFor="startDate">Start date</label>
                      <input
                        id="startDate"
                        name="startDate"
                        type="date"
                        value={startDate}
                        onChange={event => setStartDate(event.target.value)}
                        min={kolkataToday()}
                        aria-describedby="start-date-hint"
                        required
                      />
                      <p id="start-date-hint">Choose today or a future date in India Standard Time.</p>
                    </div>
                    <button type="submit" className="primary-button">
                      {submitting ? 'Registering…' : 'Register policy'}
                    </button>
                  </fieldset>
                </form>
              </section>
            </>
          )}
        </>
      )}
    </div>
  )
}

export default function PolicyRegistrationPage() {
  const [query] = useSearchParams()
  const selections = query.getAll('productId')
  const productId = selections[0]

  if (selections.length === 1 && uuidPattern.test(productId)) {
    const canonicalId = productId.toLowerCase()
    return <RegistrationFlow key={canonicalId} productId={canonicalId} />
  }

  return (
    <div className="policy-registration">
      <RegistrationHeader />
      <p className="registration-card" role="alert">
        {selections.length === 0 || (selections.length === 1 && !productId)
          ? 'Select an available product from Dashboard or Recommendations before registering a policy.'
          : 'The selected product ID is invalid. Choose a product again from Dashboard or Recommendations.'}
      </p>
    </div>
  )
}
