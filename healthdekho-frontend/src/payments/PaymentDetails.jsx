import { Link } from 'react-router'
import DataTable from '../components/DataTable.jsx'
import { formatDate, formatLabel, formatMoney, formatTerm } from '../utils/insuranceDisplay.js'
import { paymentMethods } from './paymentAmounts.js'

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
    PARTIALLY_PAID: 'partial',
    OVERDUE: 'overdue',
  }[status] ?? 'neutral'
  return <span className={`payment-badge payment-badge--${tone}`}>{formatLabel(status)}</span>
}

function SummaryFields({ fields }) {
  return (
    <dl className="payment-summary-fields">
      {fields.map(([label, value]) => (
        <div key={label}><dt>{label}</dt><dd>{value}</dd></div>
      ))}
    </dl>
  )
}

export function PolicySummary({ policy }) {
  return <SummaryFields fields={[
    ['Policy Number', policy.policyNumber],
    ['Customer Name', policy.customerName],
    ['Policy Name', policy.policyName],
    ['Policy Term', formatTerm(policy.termMonths)],
    ['Policy Start Date', formatDate(policy.startDate)],
    ['Policy Maturity Date', formatDate(policy.maturityDate)],
    ['Total Premium Payable', formatMoney(policy.totalPremiumPayable)],
    ['Total Premium Paid', formatMoney(policy.totalPremiumPaid)],
    ['Total Remaining Premium', formatMoney(policy.totalRemainingPremiumAmount)],
    ['Policy Payment Status', paymentBadge(policy.policyPaymentStatus)],
  ]} />
}

const scheduleColumns = [
  { field: 'installmentNumber', label: 'Installment Number' },
  moneyColumn('scheduledPremiumAmount', 'Scheduled Premium Amount'),
  { field: 'dueDate', label: 'Due Date', format: formatDate },
  { field: 'gracePeriodEndDate', label: 'Grace Period End Date', format: formatDate },
  { field: 'paymentStatus', label: 'Payment Status', format: paymentBadge },
  moneyColumn('outstandingPremium', 'Outstanding Premium'),
  moneyColumn('applicablePenalty', 'Applicable Penalty'),
]

export function InstallmentSchedule({ installments, selected, onToggle, canSelect, disabled }) {
  const columns = [
    ...scheduleColumns,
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
      ) : <span aria-label="Unavailable for selection">—</span>,
    },
  ]

  return <DataTable labelledBy="payment-schedule-title" columns={columns} rows={installments} rowId="installmentNumber" />
}

const historyColumns = [
  { field: 'paymentDate', label: 'Payment Date', format: formatDate },
  moneyColumn('amountPaid', 'Amount Paid'),
  moneyColumn('penaltyAmount', 'Penalty Amount'),
  { field: 'transactionReference', label: 'Transaction Reference' },
  { field: 'paymentMethod', label: 'Payment Method', format: methodLabel },
]

const customerHistoryColumns = [
  { field: 'policyNumber', label: 'Policy Number', format: number => (
    <Link className="text-link" to={`/payments?policyNumber=${encodeURIComponent(number)}`}>{number}</Link>
  ) },
  ...historyColumns,
]

export function PaymentHistory({ entries, customerWide = false }) {
  const columns = customerWide ? customerHistoryColumns : historyColumns
  const emptyMessage = customerWide ? 'No payments on this page.' : 'There are no payments for this policy yet.'
  return entries.length
    ? <DataTable labelledBy="payment-history-title" columns={columns} rows={entries} rowId="transactionReference" />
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
  const fields = [
    ['Policy Number', receipt.policyNumber],
    ['Payment Date', formatDate(receipt.paymentDate)],
    ['Payment Method', methodLabel(receipt.paymentMethod)],
    ['Total Amount Paid', formatMoney(receipt.totalAmountPaid)],
    ['Policy Payment Status', paymentBadge(receipt.policyPaymentStatus)],
  ]
  if (receipt.createdAt) {
    fields.splice(2, 0, ['Processing Time', `${processingTime.format(new Date(receipt.createdAt))} IST`])
  }

  return (
    <section className="payment-card" aria-labelledby="payment-receipt-title">
      <div className="payment-card-body">
        <p className="notice notice-success" role="status">Payment recorded successfully.</p>
        <h2 id="payment-receipt-title">Payment receipt</h2>
        <SummaryFields fields={fields} />
        <h3 id="payment-allocations-title">Installment allocations</h3>
      </div>
      <DataTable
        labelledBy="payment-allocations-title"
        columns={allocationColumns}
        rows={receipt.allocations}
        rowId="transactionReference"
      />
    </section>
  )
}
