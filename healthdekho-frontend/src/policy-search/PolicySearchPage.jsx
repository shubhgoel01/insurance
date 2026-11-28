import { useRef, useState } from 'react'
import { Link } from 'react-router'
import { readPolicies } from '../api/insuranceReads.js'
import { useApiRead } from '../api/useApiRead.js'
import DataTable from '../components/DataTable.jsx'
import FeatureIntro from '../components/FeatureIntro.jsx'
import Feedback from '../components/Feedback.jsx'
import FormField from '../components/FormField.jsx'
import Icon from '../components/Icon.jsx'
import SkippedRecordsNotice from '../components/SkippedRecordsNotice.jsx'
import StatusBadge from '../components/StatusBadge.jsx'
import { useCustomerProfile } from '../profile/useCustomerProfile.js'
import { kolkataToday } from '../registration/registrationApi.js'
import { formatDate, formatLabel, formatMoney } from '../utils/insuranceDisplay.js'
import { emptyCriteria, matchingPolicies, policySearchCriteria, policySearchPageSize, readSearchDetails, validatePolicySearch } from './policySearch.js'
import './PolicySearchPage.css'

const tones = { FULLY_PAID: 'success', PARTIALLY_PAID: 'warning', OVERDUE: 'error', UNPAID: 'neutral' }
const paymentMoney = (field, label) => ({
  field, label, number: true, format: (_, row) => row.payment ? formatMoney(row.payment[field]) : row.paymentMessage,
})

const columns = [
  { field: 'policyNumber', label: 'Policy Identifier' },
  { field: 'customerName', label: 'Customer Name' },
  { field: 'dateOfBirth', label: 'Date of Birth', format: formatDate },
  { field: 'policyName', label: 'Policy Name' },
  { field: 'policyType', label: 'Policy Type', format: formatLabel },
  { field: 'startDate', label: 'Policy Start Date', format: formatDate },
  { field: 'maturityDate', label: 'Policy Maturity Date', format: formatDate },
  paymentMoney('totalPremiumPayable', 'Total Premium Payable'),
  {
    field: 'paymentStatus',
    label: 'Premium Payment Status',
    format: (_, row) => row.payment
      ? <StatusBadge tone={tones[row.payment.policyPaymentStatus]}>{formatLabel(row.payment.policyPaymentStatus)}</StatusBadge>
      : row.paymentMessage,
  },
  paymentMoney('totalPremiumPaid', 'Total Premium Paid'),
  paymentMoney('totalRemainingPremiumAmount', 'Remaining Premium'),
  {
    field: 'paymentLink',
    label: 'Action',
    format: (_, row) => (
      <Link className="data-table-action" to={`/payments?${new URLSearchParams({ policyNumber: row.policyNumber })}`}
        aria-label={`View payments for ${row.policyNumber}`}>
        View payments <Icon name="arrow-right" />
      </Link>
    ),
  },
]

function PolicySearchTable({ pageRows, customer }) {
  const paymentDetails = useApiRead(readSearchDetails, pageRows.map(row => row.policyNumber).join('|'), 'Could not load payment details.')
  const failed = Object.values(paymentDetails.data ?? {}).find(result => result.status === 'error')
  const failureMessage = paymentDetails.message ?? failed?.message

  const rows = pageRows.map(row => ({
    ...row,
    customerName: customer.fullName,
    dateOfBirth: customer.dateOfBirth,
    payment: paymentDetails.data?.[row.policyNumber]?.data,
    paymentMessage: paymentDetails.status === 'loading' ? 'Loading…' : 'Unavailable',
  }))

  return (
    <>
      {failureMessage && (
        <div className="policy-search-feedback">
          <Feedback tone="error">{failureMessage}</Feedback>
          <button className="secondary-button" type="button" onClick={paymentDetails.retry}>Retry payment details</button>
        </div>
      )}
      <p className="policy-search-scroll" id="policy-search-scroll">Scroll horizontally to view all policy fields.</p>
      <DataTable labelledBy="policy-search-results" describedBy="policy-search-scroll"
        columns={columns} rows={rows} rowId="policyNumber" stackOnMobile={false} />
    </>
  )
}

function PolicySearchResults({ policies, customer }) {
  const [page, setPage] = useState(0)
  const heading = useRef(null)
  const pageCount = Math.ceil(policies.length / policySearchPageSize)
  const activePage = Math.min(page, Math.max(0, pageCount - 1))
  const offset = activePage * policySearchPageSize

  function changePage(next) {
    setPage(next)
    heading.current?.focus()
  }

  return (
    <section className="policy-search-card policy-search-results" aria-labelledby="policy-search-results">
      <div className="policy-search-results-heading">
        <h2 id="policy-search-results" ref={heading} tabIndex={-1}>Matching policies</h2>
        <p role="status">{policies.length} {policies.length === 1 ? 'policy' : 'policies'}</p>
      </div>
      {policies.length > 0 ? (
        <>
          <PolicySearchTable pageRows={policies.slice(offset, offset + policySearchPageSize)} customer={customer} />
          {pageCount > 1 && (
            <nav className="policy-search-pagination" aria-label="Policy search pages">
              <span>Page {activePage + 1} of {pageCount}</span>
              <div>
                <button className="secondary-button" type="button" disabled={activePage === 0}
                  onClick={() => changePage(activePage - 1)}>Previous</button>
                <button className="secondary-button" type="button" disabled={activePage + 1 === pageCount}
                  onClick={() => changePage(activePage + 1)}>Next</button>
              </div>
            </nav>
          )}
        </>
      ) : <div className="policy-search-feedback"><Feedback>No policies match these criteria.</Feedback></div>}
    </section>
  )
}

export default function PolicySearchPage() {
  const policies = useApiRead(readPolicies, undefined, 'Could not load your policies.')
  const profile = useCustomerProfile()
  const [draft, setDraft] = useState(emptyCriteria)
  const [criteria, setCriteria] = useState(null)
  const [errors, setErrors] = useState({})
  const ready = policies.status === 'ready' && profile.status === 'ready'
  const loading = policies.status === 'loading' || profile.status === 'loading'

  function update(field, value) {
    setDraft(current => ({ ...current, [field]: value }))
    setErrors({})
  }

  function search(event) {
    event.preventDefault()
    const values = policySearchCriteria(draft)
    const issues = validatePolicySearch(values)
    if (event.currentTarget.elements['policy-search-dob'].validity.badInput) issues.dateOfBirth = 'Enter a valid date of birth.'
    setErrors(issues)
    if (!Object.keys(issues).length && ready) setCriteria(values)
  }

  function clear() {
    setDraft(emptyCriteria)
    setCriteria(null)
    setErrors({})
  }

  return (
    <div className="policy-search-page">
      <FeatureIntro title="Policy search" icon="search" description="Find a policy registered to your HealthDekho account." />
      <section className="policy-search-card policy-search-form" aria-labelledby="policy-search-form-title">
        <div className="policy-search-form-heading">
          <h2 id="policy-search-form-title">Find a policy</h2>
          <p>Search by customer name, or by policy number with an optional date of birth.</p>
        </div>
        <form onSubmit={search} noValidate>
          {errors.form && <Feedback tone="error">{errors.form}</Feedback>}
          <div className="policy-search-fields">
            <FormField id="policy-search-name" label="Customer name" value={draft.customerName}
              onChange={event => update('customerName', event.target.value)} />
            <FormField id="policy-search-number" label="Policy identifier" value={draft.policyNumber}
              placeholder="HDP-2026-0001" error={errors.policyNumber}
              onChange={event => update('policyNumber', event.target.value)} />
            <FormField id="policy-search-dob" label="Date of birth" type="date" value={draft.dateOfBirth} max={kolkataToday()}
              error={errors.dateOfBirth} onChange={event => update('dateOfBirth', event.target.value)} />
          </div>
          <div className="policy-search-actions">
            <button className="primary-button" type="submit" disabled={!ready}><Icon name="search" /> Search policies</button>
            <button className="secondary-button" type="button" onClick={clear}>Clear</button>
          </div>
        </form>
        {loading && <Feedback>Loading your account and policies…</Feedback>}
        {[['profile', profile], ['policies', policies]].map(([name, source]) => source.status === 'error' && (
          <div className="policy-search-feedback" key={name}>
            <Feedback tone="error">{source.message}</Feedback>
            <button className="secondary-button" type="button" onClick={source.retry}>Retry {name}</button>
          </div>
        ))}
        <SkippedRecordsNotice count={policies.data?.skipped} />
      </section>
      {ready && criteria && (
        <PolicySearchResults key={JSON.stringify(criteria)} policies={matchingPolicies(policies.data.items, profile.data, criteria)}
          customer={profile.data} />
      )}
    </div>
  )
}
