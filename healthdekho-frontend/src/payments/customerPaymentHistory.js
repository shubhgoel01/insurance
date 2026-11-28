import { isRecord, requireResponse } from '../api/responseValidation.js'
import { paymentResponseConfig, toPaise } from './paymentAmounts.js'
import { validatePaymentHistory } from './paymentResponses.js'

export const historyPageSize = 20
export const emptyHistoryFilters = { search: '', method: '', from: '', to: '' }

export async function readCustomerPaymentHistory(client, page, signal) {
  const { data } = await client.get('/api/payments/history', {
    ...paymentResponseConfig,
    params: { page, size: historyPageSize },
    signal,
  })
  requireResponse(data, value => isRecord(value) && Array.isArray(value.items)
    && value.page === page && value.size === historyPageSize && typeof value.hasNext === 'boolean',
  'Unexpected payment history response.')
  const { items, skipped } = validatePaymentHistory(data.items, true)
  return skipped ? { ...data, items, skipped } : data
}

export function invalidDateRange({ from, to }) {
  return Boolean(from && to && from > to)
}

export function hasHistoryFilters({ search, method, from, to }) {
  return Boolean(search.trim() || method || from || to)
}

export function filterHistoryPage(items, { search, method, from, to }) {
  const query = search.trim().toLowerCase()
  return items.filter(item => (
    (!query || item.policyNumber.toLowerCase().includes(query) || item.transactionReference.toLowerCase().includes(query))
    && (!method || item.paymentMethod === method)
    // The DTO provides a date-only ISO value in the backend's business calendar.
    && (!from || item.paymentDate >= from)
    && (!to || item.paymentDate <= to)
  ))
}

function sumPaise(items, field) {
  let total = 0n
  for (const item of items) {
    const paise = toPaise(item[field])
    if (paise == null) return null
    total += paise
  }
  return total
}

export function summarizeHistoryPage(items) {
  return {
    transactions: items.length,
    amountPaid: sumPaise(items, 'amountPaid'),
    penaltyAmount: sumPaise(items, 'penaltyAmount'),
  }
}
