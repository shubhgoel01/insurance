import { useEffect, useRef, useState } from 'react'
import { Link } from 'react-router'
import { readPolicies, readProducts } from '../api/insuranceReads.js'
import { useApiRead } from '../api/useApiRead.js'
import familyCover from '../assets/family-cover.jpg'
import DataTable from '../components/DataTable.jsx'
import Feedback from '../components/Feedback.jsx'
import Icon from '../components/Icon.jsx'
import PageHeader from '../components/PageHeader.jsx'
import SkippedRecordsNotice from '../components/SkippedRecordsNotice.jsx'
import StatusBadge from '../components/StatusBadge.jsx'
import { readPolicyPaymentStatus } from '../payments/paymentApi.js'
import { useCustomerProfile } from '../profile/useCustomerProfile.js'
import { formatDate, formatLabel, formatMoney, formatTerm } from '../utils/insuranceDisplay.js'
import './DashboardPage.css'

const countFormat = new Intl.NumberFormat('en-IN')
const policyTones = { ACTIVE: 'success', PENDING: 'warning' }
const installmentTones = { FULLY_PAID: 'success', OVERDUE: 'error', PARTIALLY_PAID: 'warning', UNPAID: 'neutral' }

const policyColumns = [
  { field: 'policyNumber', label: 'Policy Identifier' },
  { field: 'policyName', label: 'Policy Name' },
  { field: 'policyType', label: 'Policy Type', format: formatLabel },
  { field: 'termMonths', label: 'Policy Term', format: formatTerm },
  { field: 'startDate', label: 'Policy Start Date', format: formatDate },
  { field: 'maturityDate', label: 'Policy Maturity Date', format: formatDate },
  { field: 'premiumFrequency', label: 'Premium Frequency', format: formatLabel },
  {
    field: 'premiumAmount',
    label: <>Premium Amount <span className="data-table-caption">per installment</span></>,
    format: formatMoney,
    number: true,
  },
  { field: 'sumInsured', label: 'Sum Insured', format: formatMoney, number: true },
  {
    field: 'policyStatus',
    label: 'Policy Status',
    format: status => <StatusBadge tone={policyTones[status]}>{formatLabel(status)}</StatusBadge>,
  },
  {
    field: 'policyPaymentStatus',
    label: 'Installment Status',
    format: (_, { policyNumber }) => <InstallmentStatus policyNumber={policyNumber} />,
  },
  {
    field: 'payment',
    label: 'Action',
    format: (_, { policyNumber }) => (
      <Link
        className="data-table-action"
        to={`/payments?${new URLSearchParams({ policyNumber })}`}
        aria-label={`Pay premiums for ${policyNumber}`}
      >
        Pay <Icon name="arrow-right" />
      </Link>
    ),
  },
]

const quickLinks = [
  {
    title: 'Need a hand?',
    description: 'Visit Help & Support for account and policy questions.',
    icon: 'help',
    label: 'Help & Support',
    to: '/help',
  },
  {
    title: 'Find the right coverage',
    description: 'Get plan recommendations based on your preferences.',
    icon: 'recommendations',
    label: 'Get recommendations',
    to: '/recommendations',
  },
  {
    title: 'Stay on top of your premiums',
    description: 'Review past premium payments and transaction details.',
    icon: 'history',
    label: 'Payment history',
    to: '/payment-history',
  },
]

function DashboardError({ children, onRetry }) {
  return (
    <div className="dashboard-error">
      <Feedback tone="error">{children}</Feedback>
      <button className="secondary-button" type="button" onClick={onRetry}>Try again</button>
    </div>
  )
}

function Welcome({ profile }) {
  const customer = profile.data

  return (
    <section className="dashboard-welcome" aria-labelledby="dashboard-title">
      <div className="dashboard-welcome-content">
        <PageHeader
          id="dashboard-title"
          title={customer?.fullName ? `Welcome, ${customer.fullName}` : 'Welcome to HealthDekho'}
          description="Review your coverage, manage premiums, and find plans available to you."
        />
        {customer?.email && <p className="dashboard-email">{customer.email}</p>}
        {profile.status === 'loading' && <p className="dashboard-profile-status" role="status">Loading your profile…</p>}
        {profile.status === 'error' && <DashboardError onRetry={profile.retry}>{profile.message}</DashboardError>}
        <div className="dashboard-quick-actions">
          <Link className="primary-button" to="/recommendations">
            <Icon name="recommendations" /> Get recommendations
          </Link>
          <Link className="secondary-button" to="/payments">
            <Icon name="payments" /> Pay premiums
          </Link>
        </div>
      </div>
      <img className="dashboard-welcome-art" src={familyCover} alt="" width="1536" height="1024" />
    </section>
  )
}

function SummaryMetric({ label, icon, result, value, retryLabel }) {
  const display = result.status === 'ready'
    ? countFormat.format(value)
    : result.status === 'loading' ? 'Loading…' : result.timedOut ? 'Timed out' : 'Unavailable'

  return (
    <div className="dashboard-metric">
      <span className="dashboard-metric-icon"><Icon name={icon} /></span>
      <dt>{label}</dt>
      <dd className={result.status === 'ready' ? 'dashboard-metric-count' : 'dashboard-metric-state'}>
        {display}
        {result.status === 'error' && retryLabel && (
          <>
            <span className="sr-only"> {result.message}</span>
            <button className="dashboard-metric-retry" type="button" aria-label={retryLabel} onClick={result.retry}>
              Try again
            </button>
          </>
        )}
      </dd>
    </div>
  )
}

function DashboardSummary({ policies, products }) {
  return (
    <dl className="dashboard-summary" aria-label="Policy and product summary">
      <SummaryMetric label={policies.data?.skipped ? 'Policies shown' : 'Total policies'}
        icon="products" result={policies} value={policies.data?.items.length} />
      <SummaryMetric label={policies.data?.skipped ? 'Active policies shown' : 'Active policies'}
        icon="check-circle" result={policies}
        value={policies.data?.items.filter(policy => policy.policyStatus === 'ACTIVE').length} />
      <SummaryMetric label={products.data?.skipped ? 'Available products shown' : 'Available products'}
        icon="dashboard" result={products} value={products.data?.items.length}
        retryLabel="Retry loading the available product count" />
    </dl>
  )
}

function InstallmentStatus({ policyNumber }) {
  const result = useApiRead(readPolicyPaymentStatus, policyNumber, 'Could not load installment status.')
  if (result.status === 'ready') {
    return <StatusBadge tone={installmentTones[result.data]}>{formatLabel(result.data)}</StatusBadge>
  }
  return (
    <span className="dashboard-installment-state">
      {result.status === 'loading' ? 'Loading…' : result.timedOut ? 'Timed out' : 'Unavailable'}
      {result.status === 'error' && (
        <button type="button" className="dashboard-metric-retry"
          aria-label={`Retry installment status for ${policyNumber}`} onClick={result.retry}>Try again</button>
      )}
    </span>
  )
}

function PolicyTable({ rows }) {
  const [scrollOptions, setScrollOptions] = useState({ left: false, right: false })
  const scrollRegion = useRef(null)

  useEffect(() => {
    const region = scrollRegion.current
    const updateScrollOptions = () => {
      const left = region.scrollLeft > 1
      const right = region.scrollWidth - region.clientWidth - region.scrollLeft > 1
      setScrollOptions(current => current.left === left && current.right === right ? current : { left, right })
    }

    const resizeObserver = new ResizeObserver(updateScrollOptions)
    resizeObserver.observe(region)
    resizeObserver.observe(region.firstElementChild)
    region.addEventListener('scroll', updateScrollOptions, { passive: true })

    return () => {
      resizeObserver.disconnect()
      region.removeEventListener('scroll', updateScrollOptions)
    }
  }, [])

  const canScroll = scrollOptions.left || scrollOptions.right

  function scrollColumns(direction) {
    if (!scrollOptions[direction]) return
    const region = scrollRegion.current
    const pinnedColumnWidth = region.querySelector('thead th')?.offsetWidth ?? 0
    const distance = Math.max(40, region.clientWidth - pinnedColumnWidth - 24)
    region.scrollBy({ left: direction === 'left' ? -distance : distance })
  }

  return (
    <div className="dashboard-policy-table">
      {canScroll && (
        <div className="dashboard-table-tools">
          <p id="policy-table-scroll-hint">Scroll to see more columns</p>
          <div className="dashboard-scroll-controls" role="group" aria-label="Scroll policy columns">
            <button type="button" aria-label="Scroll policy columns left" aria-controls="dashboard-policy-scroll"
              aria-disabled={!scrollOptions.left} onClick={() => scrollColumns('left')}>
              <Icon name="chevron-down" />
            </button>
            <button type="button" aria-label="Scroll policy columns right" aria-controls="dashboard-policy-scroll"
              aria-disabled={!scrollOptions.right} onClick={() => scrollColumns('right')}>
              <Icon name="chevron-down" />
            </button>
          </div>
        </div>
      )}
      <DataTable id="dashboard-policy-scroll" ref={scrollRegion} labelledBy="my-policies"
        describedBy={canScroll ? 'policy-table-scroll-hint' : undefined}
        columns={policyColumns} rows={rows}
        rowId="policyNumber" stackOnMobile={false} />
    </div>
  )
}

function PolicySection({ policies }) {
  return (
    <section className="dashboard-policy-section" aria-labelledby="my-policies">
      <header className="dashboard-policy-heading">
        <span className="dashboard-section-icon"><Icon name="products" /></span>
        <h2 id="my-policies">My Policies</h2>
        <Link className="secondary-button dashboard-policy-search" to="/policy-search"><Icon name="search" /> Search policies</Link>
      </header>
      {policies.status === 'ready' && policies.data.items.length ? (
        <>
          {policies.data.skipped > 0 && (
            <div className="dashboard-policy-feedback"><SkippedRecordsNotice count={policies.data.skipped} /></div>
          )}
          <PolicyTable rows={policies.data.items} />
        </>
      ) : (
        <div className="dashboard-policy-feedback">
          {policies.status === 'loading' && <Feedback>Loading your policies…</Feedback>}
          {policies.status === 'error' && <DashboardError onRetry={policies.retry}>{policies.message}</DashboardError>}
          {policies.status === 'ready' && <Feedback>You haven’t registered any policies yet.</Feedback>}
        </div>
      )}
    </section>
  )
}

function ExploreProducts({ products }) {
  return (
    <section className="dashboard-explore" aria-labelledby="available-products">
      <div className="dashboard-explore-copy">
        <span className="dashboard-section-icon"><Icon name="dashboard" /></span>
        <div>
          <h2 id="available-products">Looking for more protection?</h2>
          <p>Explore insurance plans designed to help protect what matters most.</p>
          <SkippedRecordsNotice count={products.data?.skipped} />
          {products.status === 'ready' && products.data.items.length === 0 && (
            <p role="status">No products are currently available to register.</p>
          )}
        </div>
      </div>
      <Link className="primary-button" to="/products">Explore Available Products <Icon name="arrow-right" /></Link>
    </section>
  )
}

function QuickLinks() {
  return (
    <div className="dashboard-resources">
      {quickLinks.map(({ title, description, icon, label, to }) => (
        <Link key={to} className="dashboard-resource" to={to}>
          <span className="dashboard-section-icon"><Icon name={icon} /></span>
          <h2>{title}</h2>
          <p>{description}</p>
          <span className="dashboard-resource-label">{label}</span>
          <span className="dashboard-resource-arrow"><Icon name="arrow-right" /></span>
        </Link>
      ))}
    </div>
  )
}

export default function DashboardPage() {
  const profile = useCustomerProfile()
  const policies = useApiRead(readPolicies, undefined, 'Could not load your policies.')
  const products = useApiRead(readProducts, undefined, 'Could not load available products.')

  return (
    <div className="dashboard">
      <Welcome profile={profile} />
      <DashboardSummary policies={policies} products={products} />

      <PolicySection policies={policies} />
      <ExploreProducts products={products} />
      <QuickLinks />
    </div>
  )
}
