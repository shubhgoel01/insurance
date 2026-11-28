import { useEffect, useState } from 'react'
import { api } from '../api/client.js'
import { PaymentHistory } from './PaymentDetails.jsx'
import { paymentResponseConfig } from './paymentAmounts.js'
import './PaymentsPage.css'

function PaymentHistoryResults({ page, onPageChange }) {
  const [result, setResult] = useState({ status: 'loading' })
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    const controller = new AbortController()

    async function load() {
      try {
        const { data } = await api.get('/api/payments/history', {
          ...paymentResponseConfig,
          params: { page },
          signal: controller.signal,
        })
        if (!Array.isArray(data?.items)) throw new Error('Unexpected payment history response')
        if (!controller.signal.aborted) setResult({ status: 'ready', data })
      } catch {
        if (!controller.signal.aborted) setResult({ status: 'error' })
      }
    }

    load()
    return () => controller.abort()
  }, [page, attempt])

  function retry() {
    setResult({ status: 'loading' })
    setAttempt(previous => previous + 1)
  }

  if (result.status === 'loading') return <p className="payment-card-body" role="status">Loading payment history…</p>
  if (result.status === 'error') return (
    <div className="payment-card-body">
      <p className="payment-error" role="alert">Could not load payment history.</p>
      <button className="secondary-button" type="button" onClick={retry}>Try again</button>
      {page > 0 && <button className="secondary-button" type="button" onClick={() => onPageChange(page - 1)}>Previous page</button>}
    </div>
  )

  const { items, hasNext } = result.data
  if (page === 0 && items.length === 0) {
    return <p className="payment-card-body payment-muted" role="status">You have no payments yet.</p>
  }

  return (
    <>
      <PaymentHistory entries={items} customerWide />
      {(page > 0 || hasNext) && (
        <nav className="payment-card-body payment-history-pagination" aria-label="Payment history pages">
          <button className="secondary-button" type="button" disabled={page === 0}
            onClick={() => onPageChange(page - 1)}>Previous</button>
          <span aria-live="polite">Page {page + 1}</span>
          <button className="secondary-button" type="button" disabled={!hasNext}
            onClick={() => onPageChange(page + 1)}>Next</button>
        </nav>
      )}
    </>
  )
}

export default function PaymentHistoryPage() {
  const [page, setPage] = useState(0)

  return (
    <div className="payments-page">
      <div className="page-heading">
        <h1>Payment History</h1>
        <p>View payments across your policies, newest first.</p>
      </div>
      <section className="payment-card" aria-labelledby="payment-history-title">
        <h2 className="payment-card-body" id="payment-history-title">Transactions</h2>
        <PaymentHistoryResults key={page} page={page} onPageChange={setPage} />
      </section>
    </div>
  )
}
