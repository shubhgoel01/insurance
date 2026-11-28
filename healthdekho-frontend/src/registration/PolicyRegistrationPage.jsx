import { useEffect, useRef, useState } from 'react'
import { Link, useSearchParams } from 'react-router'
import { api } from '../api/client.js'
import { readProducts } from '../api/insuranceReads.js'
import { useApiRead } from '../api/useApiRead.js'
import Feedback from '../components/Feedback.jsx'
import FormField from '../components/FormField.jsx'
import Icon from '../components/Icon.jsx'
import PageHeader from '../components/PageHeader.jsx'
import SkippedRecordsNotice from '../components/SkippedRecordsNotice.jsx'
import { useCustomerProfile } from '../profile/useCustomerProfile.js'
import RegistrationConfirmation from './RegistrationConfirmation.jsx'
import RegistrationStep from './RegistrationStep.jsx'
import { kolkataToday, requestedProduct, startDateIssue, submitRegistration } from './registrationApi.js'
import './PolicyRegistrationPage.css'

const steps = [
  { title: 'Policy Details', icon: 'products' },
  { title: 'Installment Overview', icon: 'history' },
  { title: 'Review & Confirm', icon: 'check-circle' },
]

const idle = { status: 'idle' }

function RegistrationProgress({ current }) {
  return (
    <ol className="registration-progress" role="list" aria-label="Registration progress">
      {steps.map(({ title }, index) => (
        <li key={title} aria-current={current === index ? 'step' : undefined}>
          <span className="registration-step-marker" aria-hidden="true">
            {index < current ? <Icon name="check-circle" /> : index + 1}
          </span>
          <span>{title}</span>
          {index < current && <span className="sr-only">completed</span>}
        </li>
      ))}
    </ol>
  )
}

function RegistrationUnavailable({ profile, catalog }) {
  return (
    <div className="registration-step-content">
      {(profile.status === 'loading' || catalog.status === 'loading') && (
        <Feedback>Loading your profile and available products…</Feedback>
      )}
      {profile.status === 'error' && (
        <div className="registration-retry">
          <Feedback tone="error">{profile.message}</Feedback>
          <button className="secondary-button" type="button" onClick={profile.retry}>Retry profile</button>
        </div>
      )}
      {catalog.status === 'error' && (
        <div className="registration-retry">
          <Feedback tone="error">{catalog.message}</Feedback>
          <button className="secondary-button" type="button" onClick={catalog.retry}>Retry products</button>
        </div>
      )}
      {catalog.status === 'ready' && catalog.data.items.length === 0 && (
        <Feedback>There are no products currently available to register.</Feedback>
      )}
    </div>
  )
}

function RegistrationFlow({ preselection }) {
  const profile = useCustomerProfile()
  const catalog = useApiRead(readProducts, undefined, 'Could not load available products.')
  const [selectedId, setSelectedId] = useState(preselection.productId)
  const [startDate, setStartDate] = useState(kolkataToday)
  const [step, setStep] = useState(0)
  const [submission, setSubmission] = useState(idle)
  const [errors, setErrors] = useState(() => ({
    productId: preselection.invalid ? 'The selected product ID is invalid. Choose an available product.' : '',
  }))
  const pending = useRef(null)
  const previousStep = useRef(0)
  const heading = useRef(null)
  const productField = useRef(null)
  const startDateField = useRef(null)

  useEffect(() => () => pending.current?.abort(), [])
  useEffect(() => {
    if (step !== previousStep.current) {
      previousStep.current = step
      heading.current?.focus()
    }
  }, [step])

  const ready = profile.status === 'ready' && catalog.status === 'ready' && catalog.data.items.length > 0
  const product = catalog.data?.items.find(item => item.productId === selectedId)
  const productError = errors.productId || (catalog.status === 'ready' && selectedId && !product
    ? 'This product is no longer available for registration. Choose another product.'
    : '')
  const submitting = submission.status === 'submitting'
  const uncertain = submission.status === 'uncertain'
  const current = steps[step]

  function editField(field, value, update) {
    update(value)
    setErrors(previous => ({ ...previous, [field]: '' }))
    if (submission.status === 'error') setSubmission(idle)
  }

  function validateDetails() {
    const nextErrors = {
      productId: product ? '' : productError || 'Choose an available product.',
      startDate: startDateIssue(startDate),
    }
    setErrors(nextErrors)
    if (!nextErrors.productId && !nextErrors.startDate) return true

    if (step !== 0) setStep(0)
    else if (nextErrors.productId) productField.current?.focus()
    else startDateField.current?.focus()
    return false
  }

  async function advance(event) {
    event.preventDefault()
    if (pending.current || uncertain || !ready || !validateDetails()) return

    if (step < steps.length - 1) {
      setStep(step + 1)
      return
    }

    const controller = new AbortController()
    pending.current = controller
    setSubmission({ status: 'submitting' })

    try {
      const result = await submitRegistration(api, { productId: product.productId, startDate }, controller.signal)
      if (controller.signal.aborted) return
      setSubmission(result)
      if (result.httpStatus === 404 || result.httpStatus === 409) {
        setStep(0)
        catalog.retry()
        if (result.httpStatus === 404) profile.retry()
      }
    } finally {
      pending.current = null
    }
  }

  if (submission.status === 'success') return <RegistrationConfirmation policy={submission.data} />

  return (
    <>
      <div className="registration-banner">
        <PageHeader
          title="Register a policy"
          description="Choose a plan and start date, then review your details before you confirm."
        />
        <span className="registration-banner-icon"><Icon name="products" /></span>
      </div>
      <RegistrationProgress current={step} />

      <section className="registration-card" aria-labelledby="registration-step-title">
        <div className="registration-card-body">
          <header className="registration-section-title">
            <span className="registration-icon"><Icon name={current.icon} /></span>
            <h2 id="registration-step-title" ref={heading} tabIndex={-1}>{current.title}</h2>
          </header>
          {submission.message && <Feedback tone="error">{submission.message}</Feedback>}
          {!ready ? <RegistrationUnavailable profile={profile} catalog={catalog} /> : (
            <form onSubmit={advance} noValidate aria-busy={submitting}>
              {step === 0 && <SkippedRecordsNotice count={catalog.data.skipped} />}
              <fieldset className="registration-fields" disabled={submitting || uncertain}>
                <RegistrationStep
                  step={step} product={product} customer={profile.data} startDate={startDate}
                  inputs={step === 0 && (
                    <div className="registration-selection">
                      <FormField
                        as="select" id="productId" label="Available product" ref={productField}
                        value={product?.productId ?? ''} required error={productError}
                        onChange={event => editField('productId', event.target.value, setSelectedId)}
                      >
                        <option value="">Choose a product</option>
                        {catalog.data.items.map(item => (
                          <option key={item.productId} value={item.productId}>{item.policyName} ({item.productCode})</option>
                        ))}
                      </FormField>
                      <FormField
                        id="startDate" type="date" label="Policy start date" ref={startDateField}
                        value={startDate} min={kolkataToday()} required error={errors.startDate}
                        hint="Choose today or a future date in India Standard Time."
                        onChange={event => editField('startDate', event.target.value, setStartDate)}
                      />
                    </div>
                  )}
                />
                <div className="registration-actions">
                  {step > 0 && <button type="button" className="secondary-button" onClick={() => setStep(step - 1)}>Back</button>}
                  <button type="submit" className="primary-button">
                    {step < steps.length - 1 ? 'Continue' : submitting ? 'Registering…' : 'Register policy'}
                  </button>
                </div>
              </fieldset>
            </form>
          )}
          {uncertain && <Link className="secondary-button registration-return" to="/dashboard">Check My Policies</Link>}
        </div>
      </section>
    </>
  )
}

export default function PolicyRegistrationPage() {
  const [query] = useSearchParams()
  const preselection = requestedProduct(query)

  return (
    <div className="policy-registration">
      <RegistrationFlow key={preselection.productId || (preselection.invalid ? 'invalid' : 'new')} preselection={preselection} />
    </div>
  )
}
