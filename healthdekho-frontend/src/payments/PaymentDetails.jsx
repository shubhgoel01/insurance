import { useEffect, useRef } from 'react'
import { Link } from 'react-router'
import DataTable from '../components/DataTable.jsx'
import DetailList from '../components/DetailList.jsx'
import Icon from '../components/Icon.jsx'
import StatusBadge from '../components/StatusBadge.jsx'
import { formatDate, formatLabel, formatMoney, formatTerm } from '../utils/insuranceDisplay.js'
import { fromPaise, paymentMethods, toPaise } from './paymentAmounts.js'

const moneyColumn = (field, label) => ({ field, label, format: formatMoney, number: true })
const methodLabel = method => paymentMethods[method] ?? formatLabel(method)
const processingTime = new Intl.DateTimeFormat('en-IN', {
  dateStyle: 'medium',
  timeStyle: 'medium',
  timeZone: 'Asia/Kolkata',
})

function paymentBadge(status) {
  const tone = {
    PAID: 'success',
    FULLY_PAID: 'success',
    PARTIALLY_PAID: 'warning',
    OVERDUE: 'error',
  }[status] ?? 'neutral'
  return <StatusBadge tone={tone}>{formatLabel(status)}</StatusBadge>
}

function premiumPaid(_, row) {
  // The read DTO supplies scheduled and outstanding principal. Their difference excludes penalties.
  const scheduled = toPaise(row.scheduledPremiumAmount)
  const outstanding = toPaise(row.outstandingPremium)
  return scheduled == null || outstanding == null || outstanding > scheduled
    ? 'Unavailable'
    : formatMoney(fromPaise(scheduled - outstanding))
}

export function PolicySummary({ policy, coverage }) {
  const totals = [
    ['Total premium payable', policy.totalPremiumPayable],
    ['Total premium paid', policy.totalPremiumPaid],
    ['Outstanding premium', policy.totalRemainingPremiumAmount],
  ]

  return (
    <>
      <div className="premium-policy-identity">
        <div className="premium-policy-name">
          <span className="premium-section-icon"><Icon name="products" /></span>
          <div>
            <h3>{policy.policyName}</h3>
            <p>{policy.policyNumber}</p>
          </div>
        </div>
        <div className="premium-policy-status">
          <span>Payment status</span>
          {paymentBadge(policy.policyPaymentStatus)}
        </div>
      </div>
      <dl className="premium-policy-metrics">
        {totals.map(([label, amount]) => (
          <div key={label}><dt>{label}</dt><dd>{formatMoney(amount)}</dd></div>
        ))}
      </dl>
      <DetailList fields={[
        ['Customer name', policy.customerName],
        ['Policy term', formatTerm(policy.termMonths)],
        ['Start date', formatDate(policy.startDate)],
        ['Maturity date', formatDate(policy.maturityDate)],
        ...(coverage?.sumInsured != null ? [['Sum insured', formatMoney(coverage.sumInsured)]] : []),
        ...(coverage?.premiumFrequency ? [['Premium frequency', formatLabel(coverage.premiumFrequency)]] : []),
      ]} />
    </>
  )
}

const scheduleColumns = [
  { field: 'dueDate', label: 'Due date', format: formatDate },
  { field: 'gracePeriodEndDate', label: 'Grace period ends', format: formatDate },
  moneyColumn('scheduledPremiumAmount', 'Scheduled premium'),
  { field: 'premiumPaid', label: 'Premium paid', format: premiumPaid, number: true },
  moneyColumn('outstandingPremium', 'Outstanding premium'),
  moneyColumn('applicablePenalty', 'Applicable penalty'),
  { field: 'paymentStatus', label: 'Payment status', format: paymentBadge },
]

export function InstallmentSchedule({ installments, selected, onToggle, canSelect, disabled }) {
  const columns = [
    { field: 'installmentNumber', label: 'No.' },
    {
      field: 'selection',
      label: 'Select',
      format: (_, row) => canSelect(row) ? (
        <input
          type="checkbox"
          aria-label={`Select installment ${row.installmentNumber}`}
          checked={selected.includes(row.installmentNumber)}
          disabled={disabled}
          onChange={() => onToggle(row.installmentNumber)}
        />
      ) : <span><span aria-hidden="true">—</span><span className="sr-only">Unavailable for selection</span></span>,
    },
    ...scheduleColumns,
  ]

  return (
    <DataTable labelledBy="payment-schedule-title" describedBy="payment-schedule-scroll"
      columns={columns} rows={installments} rowId="installmentNumber" stackOnMobile={false} />
  )
}

const historyColumns = {
  date: { field: 'paymentDate', label: 'Payment Date', format: formatDate },
  paid: moneyColumn('amountPaid', 'Amount Paid'),
  penalty: moneyColumn('penaltyAmount', 'Penalty Amount'),
  reference: { field: 'transactionReference', label: 'Transaction Reference' },
  method: { field: 'paymentMethod', label: 'Payment Method', format: methodLabel },
}
const policyHistoryColumns = Object.values(historyColumns)

const customerHistoryColumns = [
  { field: 'policyNumber', label: 'Policy Number', format: number => (
    <Link className="text-link" to={`/payments?policyNumber=${encodeURIComponent(number)}`}>{number}</Link>
  ) },
  historyColumns.date, historyColumns.reference, historyColumns.method, historyColumns.paid, historyColumns.penalty,
]

export function PaymentHistory({ entries, customerWide = false }) {
  const columns = customerWide ? customerHistoryColumns : policyHistoryColumns
  const emptyMessage = customerWide ? 'No payments on this page.' : 'There are no payments for this policy yet.'
  return entries.length
    ? <DataTable labelledBy="payment-history-title" columns={columns} rows={entries} rowId="transactionReference"
        stackOnMobile={!customerWide} describedBy={customerWide ? 'customer-history-scroll-hint' : undefined} />
    : <p className="payment-card-body payment-muted" role="status">{emptyMessage}</p>
}

const allocationColumns = [
  { field: 'installmentNumber', label: 'Installment Number' },
  { field: 'transactionReference', label: 'Transaction Reference' },
  moneyColumn('amountPaid', 'Amount Paid'),
  moneyColumn('premiumApplied', 'Premium Applied'),
  moneyColumn('penaltyAmount', 'Penalty Amount'),
  moneyColumn('cumulativePremiumPaid', 'Cumulative Premium Paid'),
  moneyColumn('outstandingPremium', 'Outstanding Premium'),
  { field: 'paymentStatus', label: 'Payment Status', format: paymentBadge },
]

export function PaymentReceipt({ receipt }) {
  const heading = useRef(null)
  useEffect(() => { heading.current?.focus() }, [])

  const fields = [
    ['Policy number', receipt.policyNumber],
    ['Payment date', formatDate(receipt.paymentDate)],
    ['Payment method', methodLabel(receipt.paymentMethod)],
    ['Policy payment status', paymentBadge(receipt.policyPaymentStatus)],
  ]
  if (receipt.createdAt) {
    fields.splice(2, 0, ['Processing time', `${processingTime.format(new Date(receipt.createdAt))} IST`])
  }

  return (
    <section className="payment-card premium-receipt" aria-labelledby="payment-receipt-title">
      <div className="payment-card-body">
        <div className="premium-receipt-heading">
          <div className="premium-section-heading">
            <span className="premium-section-icon"><Icon name="check-circle" /></span>
            <div>
              <h2 id="payment-receipt-title" tabIndex={-1} ref={heading}>Payment receipt</h2>
              <p role="status">Payment recorded successfully.</p>
            </div>
          </div>
          <dl className="premium-receipt-amount">
            <dt>Total amount paid</dt>
            <dd>{formatMoney(receipt.totalAmountPaid)}</dd>
          </dl>
        </div>
        <DetailList fields={fields} />
        <h3 id="payment-allocations-title">Transactions and updated installment balances</h3>
      </div>
      <DataTable
        labelledBy="payment-allocations-title"
        columns={allocationColumns}
        rows={receipt.allocations}
        rowId="transactionReference"
      />
      <div className="premium-receipt-actions">
        <Link to="/dashboard" className="secondary-button">Back to Dashboard</Link>
        <Link to="/payment-history" className="primary-button">View Payment History</Link>
      </div>
    </section>
  )
}
