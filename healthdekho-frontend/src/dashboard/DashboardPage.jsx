import { useEffect, useState } from 'react'
import { Link } from 'react-router'
import { api } from '../api/client.js'
import DataTable from '../components/DataTable.jsx'
import RegisterPolicyLink from '../components/RegisterPolicyLink.jsx'
import { useCustomerProfile } from '../profile/useCustomerProfile.js'
import { formatDate, formatLabel, formatMoney, formatTerm } from '../utils/insuranceDisplay.js'
import './DashboardPage.css'

function policyStatus(value) {
  const tone = value === 'ACTIVE' ? 'active' : value === 'PENDING' ? 'pending' : 'neutral'
  return <span className={`dashboard-badge dashboard-badge--${tone}`}>{formatLabel(value)}</span>
}

function actionUrl(path, field, value) {
  return `${path}?${new URLSearchParams({ [field]: value })}`
}

const productDetails = [
  { field: 'policyName', label: 'Policy Name' },
  { field: 'policyType', label: 'Policy Type', format: formatLabel },
  { field: 'termMonths', label: 'Policy Term', format: formatTerm },
]
const premiumFrequency = { field: 'premiumFrequency', label: 'Premium Frequency', format: formatLabel }
const premiumAmount = {
  field: 'premiumAmount',
  label: 'Premium Amount per Installment',
  format: formatMoney,
  number: true,
}
const sumInsured = { field: 'sumInsured', label: 'Sum Insured', format: formatMoney, number: true }

const policyColumns = [
  { field: 'policyNumber', label: 'Policy Identifier' },
  ...productDetails,
  { field: 'startDate', label: 'Policy Start Date', format: formatDate },
  { field: 'maturityDate', label: 'Policy Maturity Date', format: formatDate },
  premiumFrequency,
  premiumAmount,
  sumInsured,
  { field: 'policyStatus', label: 'Policy Status', format: policyStatus },
  {
    field: 'payments',
    label: 'Action',
    format: (_, { policyNumber }) => (
      <Link to={actionUrl('/payments', 'policyNumber', policyNumber)} aria-label={`Pay premiums for ${policyNumber}`}>
        Pay premiums
      </Link>
    ),
  },
]

const productColumns = [
  { field: 'productCode', label: 'Product Code' },
  ...productDetails,
  sumInsured,
  premiumFrequency,
  premiumAmount,
  {
    field: 'productId',
    label: 'Action',
    format: (productId, { policyName }) => (
      <RegisterPolicyLink productId={productId} policyName={policyName} />
    ),
  },
]

const loading = { status: 'loading' }

function useDashboardRows(endpoint) {
  const [result, setResult] = useState(loading)
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    const controller = new AbortController()

    async function loadRows() {
      try {
        const { data } = await api.get(endpoint, { signal: controller.signal })
        if (controller.signal.aborted) return
        setResult(Array.isArray(data) ? { status: 'ready', rows: data } : { status: 'error' })
      } catch {
        if (!controller.signal.aborted) setResult({ status: 'error' })
      }
    }

    loadRows()
    return () => controller.abort()
  }, [endpoint, attempt])

  function retry() {
    setResult(loading)
    setAttempt(previous => previous + 1)
  }

  return { ...result, retry }
}

function DashboardSection({ id, title, result, columns, rowId, emptyMessage }) {
  return (
    <section className="dashboard-section" aria-labelledby={id}>
      <header className="dashboard-section-header">
        <h2 id={id}>{title}</h2>
      </header>
      <div aria-busy={result.status === 'loading'}>
        {result.status === 'loading' && <p className="dashboard-state" role="status">Loading {title.toLowerCase()}…</p>}
        {result.status === 'error' && (
          <div className="dashboard-state dashboard-state--error">
            <p role="alert">Could not load {title.toLowerCase()}.</p>
            <button type="button" className="secondary-button" onClick={result.retry}>Try again</button>
          </div>
        )}
        {result.status === 'ready' && (result.rows.length ? (
          <DataTable labelledBy={id} columns={columns} rows={result.rows} rowId={rowId} />
        ) : <p className="dashboard-state" role="status">{emptyMessage}</p>)}
      </div>
    </section>
  )
}

export default function DashboardPage() {
  const profile = useCustomerProfile()
  const policies = useDashboardRows('/api/policies')
  const products = useDashboardRows('/api/products/available')

  return (
    <div className="dashboard">
      <header className="dashboard-heading">
        <h1>Dashboard</h1>
        <Link to="/recommendations">Explore recommendations</Link>
      </header>
      <section className="dashboard-overview" aria-label="Customer overview">
        <div>
          {profile.data && <><h2>Welcome, {profile.data.fullName}</h2><p>{profile.data.email}</p></>}
          {profile.status === 'loading' && <p role="status">Loading your profile…</p>}
          {profile.status === 'error' && (
            <div className="dashboard-overview-error">
              <p role="alert">Could not load your profile.</p>
              <button type="button" className="secondary-button" onClick={profile.retry}>Try again</button>
            </div>
          )}
        </div>
        <dl>
          <div><dt>Total policies</dt><dd>{policies.rows?.length ?? (policies.status === 'loading' ? 'Loading…' : 'Unavailable')}</dd></div>
          <div><dt>Available products</dt><dd>{products.rows?.length ?? (products.status === 'loading' ? 'Loading…' : 'Unavailable')}</dd></div>
        </dl>
      </section>
      <DashboardSection
        id="my-policies"
        title="My Policies"
        result={policies}
        columns={policyColumns}
        rowId="policyNumber"
        emptyMessage="You haven’t registered any policies yet."
      />
      <DashboardSection
        id="available-products"
        title="Available Products"
        result={products}
        columns={productColumns}
        rowId="productId"
        emptyMessage="No insurance products are currently available to register."
      />
    </div>
  )
}
