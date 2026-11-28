import assert from 'node:assert/strict'
import { test } from 'node:test'
import react from '@vitejs/plugin-react'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router'
import { createServer } from 'vite'
import {
  emptyHistoryFilters, filterHistoryPage, invalidDateRange, readCustomerPaymentHistory, summarizeHistoryPage,
} from '../src/payments/customerPaymentHistory.js'

const items = [
  { policyNumber: 'HDP-2026-0001', paymentDate: '2026-11-28', paymentMethod: 'UPI', amountPaid: '99.50', penaltyAmount: '4.50', transactionReference: 'PAY-REF-34' },
  { policyNumber: 'HDP-2026-0002', paymentDate: '2026-11-28', paymentMethod: 'NET_BANKING', amountPaid: '20.50', penaltyAmount: '0.00', transactionReference: 'PAY-REF-35' },
  { policyNumber: 'HDP-2026-0001', paymentDate: '2026-11-18', paymentMethod: 'DEBIT_CARD', amountPaid: '10.05', penaltyAmount: '1.01', transactionReference: 'PAY-REF-16' },
]

test('customer history requests the existing 20-row server slice and preserves its order and decimals', async () => {
  const signal = new AbortController().signal
  const data = { items, page: 1, size: 20, hasNext: true }
  const client = { get: async (path, config) => {
    assert.equal(path, '/api/payments/history')
    assert.deepEqual(config.params, { page: 1, size: 20 })
    assert.equal(config.signal, signal)
    assert.deepEqual(config.transformResponse[0]('{"amountPaid":99999999999999999.99}'), {
      amountPaid: '99999999999999999.99',
    })
    return { data }
  } }
  assert.equal(await readCustomerPaymentHistory(client, 1, signal), data)
  await assert.rejects(readCustomerPaymentHistory({ get: async () => ({ data }) }, 0), /Unexpected/)
  await assert.rejects(readCustomerPaymentHistory({ get: async () => ({ data: { ...data, hasNext: undefined } }) }, 1), /Unexpected/)
})

test('current-page filters match transaction references and policy numbers, and combine with method and date', () => {
  const filter = overrides => filterHistoryPage(items, { ...emptyHistoryFilters, ...overrides })
  assert.deepEqual(filter({ search: '  pay-ref-35  ' }), [items[1]])
  assert.deepEqual(filter({ search: 'hdp-2026-0001' }), [items[0], items[2]])
  assert.deepEqual(filter({ search: '2026-0001', method: 'DEBIT_CARD' }), [items[2]])
  assert.deepEqual(filter({ from: '2026-11-28', to: '2026-11-28' }), items.slice(0, 2))
  assert.deepEqual(filter({ search: '2026-0001', from: '2026-11-28', to: '2026-11-28' }), [items[0]])
  assert.deepEqual(filter({ to: '2026-11-18' }), [items[2]])
  assert.deepEqual(filter({ search: 'Insurance product name' }), [])
  assert.deepEqual(filter({}), items)
  assert.equal(invalidDateRange({ from: '2026-11-28', to: '2026-11-18' }), true)
  assert.equal(invalidDateRange({ from: '2026-11-28', to: '2026-11-28' }), false)
})

test('current-page money summaries add backend values exactly, with penalties already included in the paid amount', () => {
  assert.deepEqual(summarizeHistoryPage(items), { transactions: 3, amountPaid: 13005n, penaltyAmount: 551n })
  assert.equal(summarizeHistoryPage([{ amountPaid: '99999999999999999.99', penaltyAmount: '0.00' }, items[0]]).amountPaid, 10000000000000009949n)
  assert.equal(summarizeHistoryPage([{ ...items[0], amountPaid: undefined }]).amountPaid, null)
})

test('the responsive history table, pagination and states reflect the server page', async () => {
  const vite = await createServer({
    configFile: false,
    plugins: [react()],
    appType: 'custom',
    optimizeDeps: { noDiscovery: true },
    server: { middlewareMode: true, ws: false, hmr: false, watch: null },
  })
  try {
    const { HistoryPagination, HistoryResults } = await vite.ssrLoadModule('/src/payments/PaymentHistoryPage.jsx')
    const { default: CustomerHistoryFilters } = await vite.ssrLoadModule('/src/payments/CustomerHistoryFilters.jsx')
    const { PaymentHistory } = await vite.ssrLoadModule('/src/payments/PaymentDetails.jsx')
    const render = (Component, props) => renderToStaticMarkup(createElement(MemoryRouter, null, createElement(Component, props)))
    const ready = (page, hasNext, pageItems = items) => ({ status: 'ready', data: { page, size: 20, hasNext, items: pageItems } })
    const table = render(HistoryResults, { page: 0, result: ready(0, false), filters: emptyHistoryFilters })
    for (const value of ['Policy Number', 'Payment Date', 'Transaction Reference', 'Payment Method', 'Amount Paid',
      'Penalty Amount', '28 Nov 2026', '₹99.50', '₹4.50', 'Net Banking', 'Showing 3 of 3 transactions']) {
      assert.ok(table.includes(value), `Missing history detail ${value}`)
    }
    assert.match(table, /href="\/payments\?policyNumber=HDP-2026-0001"/)
    assert.match(table, /class="data-table"/)
    assert.match(table, /aria-describedby="customer-history-scroll-hint"/)
    assert.doesNotMatch(table, /Installment Number/)
    assert.match(render(PaymentHistory, { entries: items }), /data-table--stacked/)

    const filtered = render(HistoryResults, { page: 0, result: ready(0, true), filters: { ...emptyHistoryFilters, method: 'UPI' } })
    assert.match(filtered, /Showing 1 of 3 transactions/)
    assert.doesNotMatch(filtered, /PAY-REF-35/)
    const none = render(HistoryResults, { page: 0, result: ready(0, true), filters: { ...emptyHistoryFilters, search: 'no match' } })
    assert.match(none, /No transactions on this page match your filters/)
    const filters = render(CustomerHistoryFilters, { items, filters: emptyHistoryFilters })
    assert.match(filters, /Search and filters apply to this page only/)
    assert.doesNotMatch(filters, /Credit Card/)

    const firstPage = render(HistoryPagination, { page: 0, result: ready(0, true) })
    assert.match(firstPage, /disabled="">Previous/)
    assert.doesNotMatch(firstPage, /disabled="">Next/)
    const lastPage = render(HistoryPagination, { page: 1, result: ready(1, false) })
    assert.match(lastPage, /Page 2/)
    assert.match(lastPage, /Up to 20 per page/)
    assert.doesNotMatch(lastPage, /disabled="">Previous/)
    assert.match(lastPage, /disabled="">Next/)

    assert.match(render(HistoryResults, { page: 0, result: ready(0, false, []) }), /You have no recorded payments yet/)
    assert.match(render(HistoryResults, { page: 1, result: ready(1, false, []) }), /There are no transactions on this page/)
    const error = render(HistoryResults, { page: 0, result: { status: 'error' } })
    assert.match(error, /role="alert"/)
    assert.match(error, /Try again/)
    assert.match(render(HistoryResults, { page: 0, result: { status: 'loading' } }), /Loading payment history/)
  } finally {
    await vite.close()
  }
})
