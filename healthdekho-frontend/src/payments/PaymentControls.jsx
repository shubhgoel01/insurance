import { useState } from 'react'
import Feedback from '../components/Feedback.jsx'
import FormField from '../components/FormField.jsx'
import Icon from '../components/Icon.jsx'
import SkippedRecordsNotice from '../components/SkippedRecordsNotice.jsx'
import { formatMoney } from '../utils/insuranceDisplay.js'
import { fromPaise, paymentMethods } from './paymentAmounts.js'
import { validPolicyNumber } from './paymentSelection.js'

const policyNumberError = 'Enter a policy number in the format HDP-2026-0001.'

export function PaymentHeading({ id, icon, children, description }) {
  return (
    <div className="premium-section-heading">
      <span className="premium-section-icon"><Icon name={icon} /></span>
      <div>
        <h2 id={id}>{children}</h2>
        {description && <p>{description}</p>}
      </div>
    </div>
  )
}

export function PaymentPolicyPicker({ policyNumber, policies, onSelect, disabled }) {
  const [draft, setDraft] = useState(null)
  const entry = draft?.policyNumber === policyNumber ? draft : null
  const value = entry?.value ?? policyNumber
  const error = entry?.error ?? (policyNumber && !validPolicyNumber(policyNumber) ? policyNumberError : '')
  const options = policies.data?.items ?? []
  const selected = options.some(policy => policy.policyNumber === policyNumber) ? policyNumber : ''

  function search(event) {
    event.preventDefault()
    if (disabled) return
    const number = value.trim()
    if (!validPolicyNumber(number)) {
      setDraft({ policyNumber, value, error: number ? policyNumberError : 'Enter a policy number.' })
      return
    }
    setDraft(null)
    onSelect(number)
  }

  return (
    <section className="payment-card payment-card-body" aria-labelledby="payment-search-title">
      <PaymentHeading id="payment-search-title" icon="products"
        description="Choose one of your policies or enter its exact policy number.">
        Find a policy
      </PaymentHeading>
      <div className="premium-policy-picker">
        <FormField as="select" id="owned-payment-policy" label="Your policies" value={selected}
          disabled={disabled || options.length === 0}
          onChange={event => { setDraft(null); onSelect(event.target.value) }}>
          <option value="" disabled>
            {policies.status === 'loading' ? 'Loading your policies…' : options.length ? 'Choose a policy' : 'No policies to choose from'}
          </option>
          {options.map(policy => (
            <option key={policy.policyNumber} value={policy.policyNumber}>{policy.policyName} · {policy.policyNumber}</option>
          ))}
        </FormField>
        <form className="premium-policy-search" onSubmit={search}>
          <FormField id="payment-policy-number" label="Policy number" placeholder="HDP-2026-0001"
            value={value} error={error} disabled={disabled} autoCapitalize="characters" spellCheck={false}
            onChange={event => setDraft({ policyNumber, value: event.target.value, error: '' })} />
          <button className="primary-button" disabled={disabled} type="submit">Find policy</button>
        </form>
      </div>
      {policies.status === 'loading' && <p className="premium-picker-state" role="status">Loading your policies…</p>}
      <SkippedRecordsNotice count={policies.data?.skipped} />
      {policies.status === 'ready' && options.length === 0 && (
        <Feedback>You have no policies to pay for yet.</Feedback>
      )}
      {policies.status === 'error' && (
        <div className="premium-picker-retry">
          <Feedback tone="error">{policies.message} You can still search by policy number.</Feedback>
          <button className="secondary-button" type="button" onClick={policies.retry}>Retry policy list</button>
        </div>
      )}
    </section>
  )
}

export function PaymentCheckout({
  installments, payable, penalties, amount, onAmountChange, method, onMethodChange, onSubmit, blocked, submitting,
}) {
  return (
    <section className="payment-card payment-card-body" aria-labelledby="payment-form-title">
      <PaymentHeading id="payment-form-title" icon="payments" description="Review your selection and choose a simulated payment method.">
        Submit a payment
      </PaymentHeading>
      <div className="premium-checkout">
        <div className="premium-payable">
          <label htmlFor="selected-payment-total">Total payable for selection</label>
          <output id="selected-payment-total">{formatMoney(fromPaise(payable))}</output>
          {installments.length > 0 ? (
            <>
              <dl>
                <div><dt>Outstanding premium</dt><dd>{formatMoney(fromPaise(payable - penalties))}</dd></div>
                <div><dt>Applicable penalties</dt><dd>{formatMoney(fromPaise(penalties))}</dd></div>
              </dl>
              <p>Selected installments <strong>{installments.join(', ')}</strong></p>
            </>
          ) : <p>Select an installment in the schedule to see your payment total.</p>}
        </div>
        <form onSubmit={onSubmit} aria-busy={submitting}>
          <fieldset className="premium-checkout-fields" disabled={blocked}>
            <FormField id="payment-amount" label="Amount to pay (INR)" inputMode="decimal" required
              value={amount} hint="You can enter a lower amount to make a partial payment."
              onChange={event => onAmountChange(event.target.value)} />
            <FormField id="payment-method" label="Payment method" as="select" required
              value={method} onChange={event => onMethodChange(event.target.value)}>
              <option value="">Choose a payment method</option>
              {Object.entries(paymentMethods).map(([value, label]) => <option key={value} value={value}>{label}</option>)}
            </FormField>
            <div className="premium-checkout-actions">
              <button className="primary-button" type="submit" disabled={!installments.length}>
                {submitting ? 'Submitting…' : 'Submit payment'}
              </button>
              <p>Payments are simulated. No money is transferred.</p>
            </div>
          </fieldset>
        </form>
      </div>
    </section>
  )
}
