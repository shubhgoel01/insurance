import { useEffect, useRef, useState } from 'react'
import { useSearchParams } from 'react-router'
import { api } from '../api/client.js'
import { formatMoney } from '../utils/insuranceDisplay.js'
import { InstallmentSchedule, PaymentHistory, PaymentReceipt, PolicySummary } from './PaymentDetails.jsx'
import { fromPaise, paymentBody, paymentMethods, paymentResponseConfig, toPaise } from './paymentAmounts.js'
import { canSelect, nextSelection, selectedInstallments, selectedTotal, validPolicyNumber } from './paymentSelection.js'
import './PaymentsPage.css'

const loading = { status: 'loading' }
const emptyReads = { policy: loading, schedule: loading, history: loading }
const policyNumberError = 'Enter a policy number in the format HDP-2026-0001.'
const uncertainMessage = 'Payment could not be confirmed. Refresh payment state and history, then check Payment History before trying again.'

function errorMessage(error, fallback) {
  const { status, data } = error.response ?? {}
  if (status === 404) return 'Policy not found.'
  if (typeof data?.detail === 'string' && data.detail) return data.detail
  if (status === 503) return 'The policy payment service is temporarily unavailable. Please try again later.'
  return fallback
}

async function readPayment(path, config, isValid, fallback) {
  try {
    const { data } = await api.get(path, config)
    return isValid(data) ? { status: 'ready', data } : { status: 'error', message: fallback }
  } catch (error) {
    return { status: 'error', message: errorMessage(error, fallback) }
  }
}

function usePaymentReads(basePath) {
  const [reads, setReads] = useState(emptyReads)
  const [version, setVersion] = useState(0)
  const activeRead = useRef(null)

  useEffect(() => {
    const controller = new AbortController()
    activeRead.current = controller
    const config = { ...paymentResponseConfig, signal: controller.signal }

    function setRead(key, result) {
      if (!controller.signal.aborted) setReads(previous => ({ ...previous, [key]: result }))
    }

    async function load() {
      const policy = await readPayment(basePath, config, data => Boolean(data?.policyNumber), 'Could not load the policy.')
      if (controller.signal.aborted) return
      setRead('policy', policy)
      if (policy.status !== 'ready') return

      await Promise.all([
        readPayment(`${basePath}/installments`, config, Array.isArray, 'Could not load the installment schedule.')
          .then(result => setRead('schedule', result)),
        readPayment(`${basePath}/payments`, config, Array.isArray, 'Could not load payment history.')
          .then(result => setRead('history', result)),
      ])
    }

    load()
    return () => controller.abort()
  }, [basePath, version])

  function refresh() {
    activeRead.current?.abort()
    setReads(emptyReads)
    setVersion(previous => previous + 1)
  }

  return { reads, version, refresh }
}

function PaymentSearch({ policyNumber, onSearch }) {
  const [value, setValue] = useState(policyNumber)
  const [error, setError] = useState(policyNumber && !validPolicyNumber(policyNumber) ? policyNumberError : '')

  function search(event) {
    event.preventDefault()
    const number = value.trim()
    if (!number) {
      setError('Enter a policy number.')
      return
    }
    if (!validPolicyNumber(number)) {
      setError(policyNumberError)
      return
    }
    setError('')
    setValue(number)
    onSearch(number)
  }

  return (
    <section className="payment-card payment-card-body" aria-labelledby="payment-search-title">
      <h2 id="payment-search-title">Find a policy</h2>
      <form className="payment-search" onSubmit={search}>
        <div className="form-field">
          <label htmlFor="payment-policy-number">Policy number</label>
          <input id="payment-policy-number" value={value} onChange={event => setValue(event.target.value)}
            aria-invalid={Boolean(error)} aria-describedby={error ? 'payment-policy-error' : undefined} />
          {error && <p className="field-error" id="payment-policy-error" role="alert">{error}</p>}
        </div>
        <button className="primary-button" type="submit">Find policy</button>
      </form>
    </section>
  )
}

function ReadState({ result, loadingText }) {
  if (result.status === 'ready') return null
  return result.status === 'loading'
    ? <p className="payment-muted" role="status">{loadingText}</p>
    : <p className="payment-error" role="alert">{result.message}</p>
}

function PolicyPayments({ policyNumber }) {
  const basePath = `/api/policies/by-number/${encodeURIComponent(policyNumber)}`
  const { reads, version, refresh } = usePaymentReads(basePath)
  const [selectedThrough, setSelectedThrough] = useState(null)
  const [editedAmount, setEditedAmount] = useState(null)
  const [paymentMethod, setPaymentMethod] = useState('')
  const [submission, setSubmission] = useState({ status: 'idle' })
  const pending = useRef(null)

  useEffect(() => () => pending.current?.abort(), [])

  const { policy, schedule, history } = reads
  const installments = schedule.data ?? []
  const selectedRows = selectedInstallments(installments, selectedThrough)
  const installmentNumbers = selectedRows.map(row => row.installmentNumber)
  const payable = selectedTotal(selectedRows)
  const amount = editedAmount ?? (payable > 0n ? fromPaise(payable) : '')
  const submitting = submission.status === 'submitting'
  const reviewing = submission.status === 'uncertain'
  const mustRefresh = reviewing && (version === submission.version
    || Object.values(reads).some(read => read.status !== 'ready'))
  const loadingReads = policy.status === 'loading' || (policy.status === 'ready'
    && (schedule.status === 'loading' || history.status === 'loading'))
  const blocked = submitting || loadingReads || mustRefresh

  function clearSelection() {
    setSelectedThrough(null)
    setEditedAmount(null)
  }

  function refreshPaymentState() {
    if (reviewing) clearSelection()
    else setEditedAmount(null)
    refresh()
  }

  function toggleInstallment(installmentNumber) {
    setSelectedThrough(previous => nextSelection(installments, previous, installmentNumber))
    setEditedAmount(null)
  }

  async function pay(event) {
    event.preventDefault()
    if (pending.current || blocked) return

    const paise = toPaise(amount)
    if (!selectedRows.length || paise === null || paise <= 0n || !Object.hasOwn(paymentMethods, paymentMethod)) {
      setSubmission({ status: 'error', message: 'Select installments and a payment method, and enter a positive amount with up to two decimal places.' })
      return
    }

    const controller = new AbortController()
    pending.current = controller
    setSubmission({ status: 'submitting' })

    try {
      const { status, data } = await api.post(`${basePath}/payments`, paymentBody(installmentNumbers, paise, paymentMethod), {
        ...paymentResponseConfig,
        headers: { 'Content-Type': 'application/json' },
        signal: controller.signal,
      })
      if (controller.signal.aborted) return
      if (status !== 201 || data?.policyNumber !== policy.data.policyNumber || !Array.isArray(data.allocations)) {
        setSubmission({ status: 'uncertain', version })
        return
      }
      setSubmission({ status: 'success', receipt: data })
      clearSelection()
      refresh()
    } catch (error) {
      if (controller.signal.aborted) return
      if (!error.response) {
        setSubmission({ status: 'uncertain', version })
        return
      }
      setSubmission({ status: 'error', message: errorMessage(error, 'Could not submit payment. Please try again.') })
      if ([404, 409].includes(error.response.status)) {
        clearSelection()
        refresh()
      }
    } finally {
      pending.current = null
    }
  }

  return (
    <>
      <section className="payment-card payment-card-body" aria-labelledby="payment-summary-title">
        <div className="payment-card-heading">
          <h2 id="payment-summary-title">Policy summary</h2>
          <button type="button" className="secondary-button" disabled={loadingReads || submitting} onClick={refreshPaymentState}>
            Refresh payment state
          </button>
        </div>
        <ReadState result={policy} loadingText="Loading policy details…" />
        {policy.status === 'ready' && <PolicySummary policy={policy.data} />}
      </section>
      {submission.receipt && <PaymentReceipt receipt={submission.receipt} />}
      {submission.status === 'error' && <p className="notice notice-error payment-alert" role="alert">{submission.message}</p>}
      {reviewing && (mustRefresh
        ? <p className="notice notice-error payment-alert" role="alert">{uncertainMessage}</p>
        : <p className="notice notice-success payment-alert" role="status">Payment state and history refreshed. Review Payment History before submitting again.</p>)}
      {policy.status === 'ready' && (
        <>
          <section className="payment-card" aria-labelledby="payment-schedule-title">
            <div className="payment-card-body">
              <h2 id="payment-schedule-title">Installment schedule</h2>
              <ReadState result={schedule} loadingText="Loading installments…" />
              {schedule.status === 'ready' && installments.length === 0
                && <p className="payment-muted" role="status">No installments are scheduled for this policy.</p>}
              {schedule.status === 'ready' && installments.length > 0 && !installments.some(canSelect)
                && <p className="payment-muted" role="status">No installments are available to select for payment.</p>}
              {installments.some(canSelect) && <p className="payment-muted">Selecting an installment also selects earlier installments with outstanding premium.</p>}
            </div>
            {installments.length > 0 && (
              <InstallmentSchedule
                installments={installments}
                selected={installmentNumbers}
                onToggle={toggleInstallment}
                canSelect={canSelect}
                disabled={blocked}
              />
            )}
          </section>
          {installments.some(canSelect) && (
            <section className="payment-card payment-card-body" aria-labelledby="payment-form-title">
              <h2 id="payment-form-title">Submit a payment</h2>
              <p className="payment-muted">Payments are simulated. No money is transferred.</p>
              <form onSubmit={pay} aria-busy={submitting}>
                <fieldset className="payment-form-fields" disabled={blocked}>
                  <div className="payment-total">
                    <label htmlFor="selected-payment-total">Total payable for selected installments</label>
                    <output id="selected-payment-total">{formatMoney(fromPaise(payable))}</output>
                  </div>
                  <div className="form-field">
                    <label htmlFor="payment-amount">Amount to pay (INR)</label>
                    <input id="payment-amount" inputMode="decimal" value={amount} onChange={event => setEditedAmount(event.target.value)} required />
                  </div>
                  <div className="form-field">
                    <label htmlFor="payment-method">Payment method</label>
                    <select id="payment-method" value={paymentMethod} onChange={event => setPaymentMethod(event.target.value)} required>
                      <option value="">Select a payment method</option>
                      {Object.entries(paymentMethods).map(([value, title]) => <option key={value} value={value}>{title}</option>)}
                    </select>
                  </div>
                  <button className="primary-button" type="submit" disabled={!selectedRows.length}>
                    {submitting ? 'Submitting…' : 'Submit payment'}
                  </button>
                </fieldset>
              </form>
            </section>
          )}
          <section className="payment-card" aria-labelledby="payment-history-title">
            <div className="payment-card-body">
              <h2 id="payment-history-title">Payment history</h2>
              <p className="payment-muted">History shows payment dates. Use the payment receipt for processing times and installment numbers.</p>
              <ReadState result={history} loadingText="Loading payment history…" />
            </div>
            {history.status === 'ready' && <PaymentHistory entries={history.data} />}
          </section>
        </>
      )}
    </>
  )
}

export default function PaymentsPage() {
  const [query, setQuery] = useSearchParams()
  const policyNumber = query.get('policyNumber')?.trim() ?? ''

  return (
    <div className="payments-page">
      <h1>Payments</h1>
      <PaymentSearch key={`search-${policyNumber}`} policyNumber={policyNumber} onSearch={number => setQuery({ policyNumber: number })} />
      {validPolicyNumber(policyNumber) && <PolicyPayments key={`policy-${policyNumber}`} policyNumber={policyNumber} />}
    </div>
  )
}
