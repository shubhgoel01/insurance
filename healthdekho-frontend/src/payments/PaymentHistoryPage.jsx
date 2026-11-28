import { useRef, useState } from 'react'
import { Link } from 'react-router'
import { useApiRead } from '../api/useApiRead.js'
import Feedback from '../components/Feedback.jsx'
import Icon from '../components/Icon.jsx'
import PageHeader from '../components/PageHeader.jsx'
import SkippedRecordsNotice from '../components/SkippedRecordsNotice.jsx'
import { formatMoney } from '../utils/insuranceDisplay.js'
import CustomerHistoryFilters from './CustomerHistoryFilters.jsx'
import { PaymentHistory } from './PaymentDetails.jsx'
import {
  emptyHistoryFilters, filterHistoryPage, historyPageSize, invalidDateRange, readCustomerPaymentHistory, summarizeHistoryPage,
} from './customerPaymentHistory.js'
import { fromPaise } from './paymentAmounts.js'
import './PaymentHistoryPage.css'

function HistorySummary({ items, skipped }) {
  const { transactions, amountPaid, penaltyAmount } = summarizeHistoryPage(items)
  const displayAmount = amount => amount == null ? 'Unavailable' : formatMoney(fromPaise(amount))
  const metrics = [
    ['Transactions', transactions, 'history'],
    ['Amount paid', displayAmount(amountPaid), 'payments'],
    ['Penalties included', displayAmount(penaltyAmount), 'alert-circle'],
  ]

  return (
    <section aria-labelledby="history-summary-title">
      <div className="customer-history-summary-heading">
        <h2 id="history-summary-title">{skipped ? 'Totals for valid transactions on this page' : 'Current page totals'}</h2>
        <p>Before filters · Amount paid includes penalties</p>
      </div>
      <dl className="customer-history-metrics">
        {metrics.map(([label, amount, icon]) => (
          <div key={label}>
            <dt><span className="customer-history-metric-icon"><Icon name={icon} /></span>{label}</dt>
            <dd>{amount}</dd>
          </div>
        ))}
      </dl>
    </section>
  )
}

export function HistoryPagination({ page, result, onPageChange }) {
  return (
    <nav className="customer-history-pagination" aria-label="Payment history pages">
      <p><strong>Page {page + 1}</strong><span>Up to {historyPageSize} per page</span></p>
      <div>
        <button className="secondary-button" type="button" disabled={page === 0 || result.status === 'loading'}
          onClick={() => onPageChange(page - 1)}>Previous</button>
        <button className="secondary-button" type="button" disabled={result.status !== 'ready' || !result.data.hasNext}
          onClick={() => onPageChange(page + 1)}>Next</button>
      </div>
    </nav>
  )
}

export function HistoryResults({ result, page, filters, onRetry }) {
  if (result.status === 'loading') return (
    <div className="customer-history-state"><Feedback>Loading payment history…</Feedback></div>
  )
  if (result.status === 'error') return (
    <div className="customer-history-state">
      <Feedback tone="error">{result.message ?? 'Could not load payment history. Try loading this page again.'}</Feedback>
      <button className="secondary-button" type="button" onClick={onRetry}>Try again</button>
    </div>
  )

  const { items, skipped } = result.data
  if (!items.length) return (
    <div className="customer-history-state">
      <Feedback>{page === 0 ? 'You have no recorded payments yet.' : 'There are no transactions on this page.'}</Feedback>
      {page === 0 && <Link className="secondary-button" to="/payments">Go to Premium Payments</Link>}
    </div>
  )
  if (invalidDateRange(filters)) return (
    <div className="customer-history-state"><Feedback>Correct the date range to see matching transactions.</Feedback></div>
  )

  const rows = filterHistoryPage(items, filters)
  return (
    <>
      {skipped > 0 && (
        <div className="customer-history-state"><SkippedRecordsNotice count={skipped} /></div>
      )}
      <div className="customer-history-results-bar">
        <p role="status">Showing {rows.length} of {items.length} {items.length === 1 ? 'transaction' : 'transactions'} on this page</p>
        {rows.length > 0 && (
          <p className="customer-history-scroll-hint" id="customer-history-scroll-hint">Scroll horizontally to see all columns.</p>
        )}
      </div>
      {rows.length ? (
        <div className="customer-history-table"><PaymentHistory entries={rows} customerWide /></div>
      ) : (
        <div className="customer-history-state">
          <Feedback>No transactions on this page match your filters.</Feedback>
        </div>
      )}
    </>
  )
}

export default function PaymentHistoryPage() {
  const [page, setPage] = useState(0)
  const result = useApiRead(readCustomerPaymentHistory, page, 'Could not load payment history. Try loading this page again.')
  const [filters, setFilters] = useState(emptyHistoryFilters)
  const resultsHeading = useRef(null)
  const items = result.data?.items ?? []

  function changePage(nextPage) {
    resultsHeading.current?.focus()
    setPage(nextPage)
    result.retry()
  }

  return (
    <div className="customer-payment-history">
      <div className="customer-history-intro">
        <PageHeader title="Payment History"
          description="Review recorded payments across your policies, newest first." />
        <span className="customer-history-intro-icon"><Icon name="history" /></span>
      </div>
      {items.length > 0 && <HistorySummary items={items} skipped={result.data.skipped} />}
      <section className="customer-history-card" aria-labelledby="payment-history-title">
        <header className="customer-history-heading">
          <h2 id="payment-history-title" ref={resultsHeading} tabIndex={-1}>Transactions</h2>
        </header>
        {items.length > 0 && <CustomerHistoryFilters items={items} filters={filters} onChange={setFilters} />}
        <HistoryResults result={result} page={page} filters={filters} onRetry={() => changePage(page)} />
        <HistoryPagination page={page} result={result} onPageChange={changePage} />
      </section>
    </div>
  )
}
