import { useEffect, useRef, useState } from 'react'
import { Link, useSearchParams } from 'react-router'
import { api } from '../api/client.js'
import { readPolicies } from '../api/insuranceReads.js'
import { requireResponse } from '../api/responseValidation.js'
import { useApiRead } from '../api/useApiRead.js'
import Feedback from '../components/Feedback.jsx'
import Icon from '../components/Icon.jsx'
import PageHeader from '../components/PageHeader.jsx'
import SkippedRecordsNotice from '../components/SkippedRecordsNotice.jsx'
import { PaymentCheckout, PaymentHeading, PaymentPolicyPicker } from './PaymentControls.jsx'
import { InstallmentSchedule, PaymentHistory, PaymentReceipt, PolicySummary } from './PaymentDetails.jsx'
import { fromPaise, paymentMethods, toPaise } from './paymentAmounts.js'
import { readPayment, submitPayment } from './paymentApi.js'
import { isPolicyPaymentDetails, validateInstallments, validatePaymentHistory } from './paymentResponses.js'
import { canSelect, nextSelection, selectedInstallments, selectedTotal, validPolicyNumber } from './paymentSelection.js'
import './PaymentsPage.css'
import './PremiumPayments.css'

const loading = { status: 'loading' }
const emptyReads = { policy: loading, schedule: loading, history: loading }

function usePaymentReads(basePath, policyNumber) {
  const [reads, setReads] = useState(emptyReads)
  const [version, setVersion] = useState(0)
  const activeRead = useRef(null)

  useEffect(() => {
    const controller = new AbortController()
    activeRead.current = controller
    const { signal } = controller

    function setRead(key, result) {
      if (!signal.aborted) setReads(previous => ({ ...previous, [key]: result }))
    }

    async function load() {
      const policy = await readPayment(api, basePath, signal, data => requireResponse(data,
        value => isPolicyPaymentDetails(value) && value.policyNumber === policyNumber), 'Could not load the policy.')
      if (signal.aborted) return
      setRead('policy', policy)
      if (policy.status !== 'ready') return

      await Promise.all([
        readPayment(api, `${basePath}/installments`, signal, validateInstallments, 'Could not load installments.')
          .then(result => setRead('schedule', result)),
        readPayment(api, `${basePath}/payments`, signal, validatePaymentHistory, 'Could not load payment history.')
          .then(result => setRead('history', result)),
      ])
    }

    load()
    return () => controller.abort()
  }, [basePath, policyNumber, version])

  function refresh() {
    activeRead.current?.abort()
    setReads(emptyReads)
    setVersion(previous => previous + 1)
  }

  return { reads, version, refresh }
}

function ReadState({ result, loadingText, onRetry, retryDisabled }) {
  if (result.status === 'ready') return null
  return result.status === 'loading'
    ? <Feedback>{loadingText}</Feedback>
    : (
      <>
        <Feedback tone="error">{result.message}</Feedback>
        {onRetry && (
          <button type="button" className="secondary-button" disabled={retryDisabled} onClick={onRetry}>Try again</button>
        )}
      </>
    )
}

function SubmissionNotice({ submission, mustRefresh, refreshing, onRefresh }) {
  const notice = useRef(null)
  useEffect(() => {
    if (submission.status === 'error' || submission.status === 'uncertain') notice.current?.focus()
  }, [submission])

  if (submission.status === 'error') {
    return <div ref={notice} tabIndex={-1}><Feedback tone="error">{submission.message}</Feedback></div>
  }
  if (submission.status !== 'uncertain') return null

  return mustRefresh ? (
    <div className="premium-uncertain" ref={notice} tabIndex={-1}>
      <Feedback tone="error">We couldn’t confirm this payment. Refresh the policy and review its payment history before trying again.</Feedback>
      <button className="secondary-button" type="button" disabled={refreshing} onClick={onRefresh}>Refresh and check payment</button>
    </div>
  ) : (
    <Feedback tone="warning">Payment state and history refreshed. Check the transactions for this policy before making another payment.</Feedback>
  )
}

function PolicyPayments({ policyNumber, coverage, locked, onSubmittingChange }) {
  const basePath = `/api/policies/by-number/${encodeURIComponent(policyNumber)}`
  const { reads, version, refresh } = usePaymentReads(basePath, policyNumber)
  const [selectedThrough, setSelectedThrough] = useState(null)
  const [editedAmount, setEditedAmount] = useState(null)
  const [paymentMethod, setPaymentMethod] = useState('')
  const [submission, setSubmission] = useState({ status: 'idle' })
  const pending = useRef(null)

  useEffect(() => () => pending.current?.abort(), [])

  const { policy, schedule, history } = reads
  const installments = schedule.data?.items ?? []
  const selectedRows = selectedInstallments(installments, selectedThrough)
  const installmentNumbers = selectedRows.map(row => row.installmentNumber)
  const payable = selectedTotal(selectedRows)
  const penalties = selectedRows.reduce((total, row) => total + toPaise(row.applicablePenalty), 0n)
  const amount = editedAmount ?? (payable > 0n ? fromPaise(payable) : '')
  const submitting = submission.status === 'submitting'
  const reviewing = submission.status === 'uncertain'
  const mustRefresh = reviewing && (version === submission.version
    || Object.values(reads).some(read => read.status !== 'ready') || history.data.skipped > 0)
  const loadingReads = policy.status === 'loading' || (policy.status === 'ready'
    && (schedule.status === 'loading' || history.status === 'loading'))
  const blocked = locked || loadingReads || mustRefresh
  const hasEligible = installments.some(canSelect)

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
    onSubmittingChange(true)
    setSubmission({ status: 'submitting' })

    try {
      const outcome = await submitPayment(api, policyNumber, installmentNumbers, paise, paymentMethod, controller.signal)
      if (controller.signal.aborted) return
      setSubmission({ ...outcome, version })
      if (outcome.status === 'success' || [404, 409].includes(outcome.httpStatus)) {
        clearSelection()
        refresh()
      }
    } finally {
      pending.current = null
      onSubmittingChange(false)
    }
  }

  return (
    <>
      {submission.receipt && <PaymentReceipt receipt={submission.receipt} />}
      <SubmissionNotice submission={submission} mustRefresh={mustRefresh} refreshing={loadingReads} onRefresh={refreshPaymentState} />
      <section className="payment-card payment-card-body" aria-labelledby="payment-summary-title">
        <div className="premium-section-top">
          <PaymentHeading id="payment-summary-title" icon="products">Policy summary</PaymentHeading>
          <button type="button" className="secondary-button" disabled={loadingReads || locked} onClick={refreshPaymentState}>
            <Icon name="history" /> Refresh payment state
          </button>
        </div>
        <ReadState result={policy} loadingText="Loading policy details…" />
        {policy.status === 'ready' && <PolicySummary policy={policy.data} coverage={coverage} />}
      </section>
      {policy.status === 'ready' && (
        <>
          <section className="payment-card premium-schedule" aria-labelledby="payment-schedule-title">
            <div className="payment-card-body">
              <PaymentHeading id="payment-schedule-title" icon="history">Installment schedule</PaymentHeading>
              <ReadState result={schedule} loadingText="Loading installments…"
                onRetry={refreshPaymentState} retryDisabled={locked || loadingReads} />
              {schedule.status === 'ready' && installments.length === 0
                && <Feedback>No installments are scheduled for this policy.</Feedback>}
              {installments.length > 0 && !hasEligible
                && <Feedback>No installments are available to select for payment.</Feedback>}
              {hasEligible && (
                <div className="premium-schedule-help">
                  <p>Choosing a later installment also selects any earlier installments with outstanding premium.</p>
                  <a className="text-link" href="#payment-form-title">Review payment selection</a>
                </div>
              )}
              {installments.length > 0 && (
                <p className="premium-scroll-hint" id="payment-schedule-scroll">Scroll horizontally to see all schedule columns.</p>
              )}
            </div>
            {installments.length > 0 && (
              <InstallmentSchedule installments={installments} selected={installmentNumbers}
                onToggle={toggleInstallment} canSelect={canSelect} disabled={blocked} />
            )}
          </section>
          {hasEligible && (
            <PaymentCheckout installments={installmentNumbers} payable={payable} penalties={penalties}
              amount={amount} onAmountChange={setEditedAmount} method={paymentMethod} onMethodChange={setPaymentMethod}
              onSubmit={pay} blocked={blocked} submitting={submitting} />
          )}
          <section className="payment-card" aria-labelledby="payment-history-title">
            <div className="payment-card-body">
              <div className="premium-section-top">
                <PaymentHeading id="payment-history-title" icon="history"
                  description="Review recorded transactions for this policy.">
                  Policy payment history
                </PaymentHeading>
                <Link to="/payment-history" className="text-link">View all payment history</Link>
              </div>
              <ReadState result={history} loadingText="Loading payment history…"
                onRetry={refreshPaymentState} retryDisabled={locked || loadingReads} />
              <SkippedRecordsNotice count={history.data?.skipped} />
            </div>
            {history.status === 'ready' && <PaymentHistory entries={history.data.items} />}
          </section>
        </>
      )}
    </>
  )
}

export default function PaymentsPage() {
  const [query, setQuery] = useSearchParams()
  const [locked, setLocked] = useState(false)
  const policies = useApiRead(readPolicies, undefined, 'Could not load your policies.')
  const policyNumber = query.get('policyNumber')?.trim() ?? ''
  const coverage = policies.data?.items.find(policy => policy.policyNumber === policyNumber)

  function selectPolicy(number) {
    if (!locked && number !== policyNumber) setQuery({ policyNumber: number })
  }

  return (
    <div className="payments-page premium-payments">
      <div className="premium-banner">
        <PageHeader title="Premium Payments" description="Review your installments, make a payment, and keep track of your receipts." />
        <span className="premium-banner-icon"><Icon name="payments" /></span>
      </div>
      <PaymentPolicyPicker policyNumber={policyNumber} policies={policies} onSelect={selectPolicy} disabled={locked} />
      {validPolicyNumber(policyNumber) && (
        <PolicyPayments key={policyNumber} policyNumber={policyNumber} coverage={coverage}
          locked={locked} onSubmittingChange={setLocked} />
      )}
    </div>
  )
}
