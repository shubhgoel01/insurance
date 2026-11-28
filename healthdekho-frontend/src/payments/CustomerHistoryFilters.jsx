import { useRef } from 'react'
import FormField from '../components/FormField.jsx'
import { formatLabel } from '../utils/insuranceDisplay.js'
import { emptyHistoryFilters, hasHistoryFilters, invalidDateRange } from './customerPaymentHistory.js'
import { paymentMethods } from './paymentAmounts.js'

export default function CustomerHistoryFilters({ items, filters, onChange }) {
  const searchField = useRef(null)
  const methods = new Set(items.map(item => item.paymentMethod))
  if (filters.method) methods.add(filters.method)
  const methodOptions = [...methods].sort()

  function update(field, value) {
    onChange({ ...filters, [field]: value })
  }

  function clear() {
    onChange(emptyHistoryFilters)
    searchField.current?.focus()
  }

  return (
    <div className="customer-history-filters" role="search" aria-label="Filter this page of payment history">
      <div className="customer-history-filter-heading">
        <p id="customer-history-filter-scope">Search and filters apply to this page only.</p>
        <button type="button" className="secondary-button" disabled={!hasHistoryFilters(filters)} onClick={clear}>Clear filters</button>
      </div>
      <div className="customer-history-filter-fields">
        <FormField id="history-search" ref={searchField} label="Transaction reference or policy number" type="search"
          placeholder="Enter a reference or policy number" aria-describedby="customer-history-filter-scope"
          value={filters.search} onChange={event => update('search', event.target.value)} />
        <FormField id="history-method" label="Payment method" as="select" value={filters.method}
          onChange={event => update('method', event.target.value)}>
          <option value="">All methods</option>
          {methodOptions.map(method => (
            <option value={method} key={method}>{paymentMethods[method] ?? formatLabel(method)}</option>
          ))}
        </FormField>
        <FormField id="history-from" label="Paid from" type="date" value={filters.from}
          onChange={event => update('from', event.target.value)} />
        <FormField id="history-to" label="Paid through" type="date" value={filters.to}
          error={invalidDateRange(filters) ? 'Use a date on or after the start date.' : undefined}
          onChange={event => update('to', event.target.value)} />
      </div>
    </div>
  )
}
