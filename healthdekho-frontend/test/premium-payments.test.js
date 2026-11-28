import assert from 'node:assert/strict'
import { test } from 'node:test'
import react from '@vitejs/plugin-react'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router'
import { createServer } from 'vite'
import { requireResponse } from '../src/api/responseValidation.js'
import { readPayment, submitPayment } from '../src/payments/paymentApi.js'
import { canSelect } from '../src/payments/paymentSelection.js'

const policyNumber = 'HDP-2026-0001'
const date = '2026-11-28'
const receipt = {
  policyNumber,
  paymentDate: date,
  createdAt: '2026-11-28T06:02:03Z',
  paymentMethod: 'UPI',
  totalAmountPaid: '35.50',
  policyPaymentStatus: 'OVERDUE',
  allocations: [{
    installmentNumber: 1,
    transactionReference: 'TXN-DEMO-REF',
    amountPaid: '35.50',
    premiumApplied: '30.00',
    penaltyAmount: '5.50',
    cumulativePremiumPaid: '30.00',
    outstandingPremium: '25.00',
    paymentStatus: 'OVERDUE',
  }],
}

test('payment submits the established numeric contract and exposes the actual receipt', async () => {
  const signal = new AbortController().signal
  const client = { post: async (path, body, config) => {
    assert.equal(path, `/api/policies/by-number/${policyNumber}/payments`)
    assert.equal(body, '{"installmentNumbers":[1,2],"amount":35.50,"paymentMethod":"UPI"}')
    assert.equal(config.headers['Content-Type'], 'application/json')
    assert.equal(config.signal, signal)
    assert.deepEqual(config.transformResponse[0]('{"totalAmountPaid":99999999999999999.99}'), {
      totalAmountPaid: '99999999999999999.99',
    })
    return { status: 201, data: receipt }
  } }
  assert.deepEqual(await submitPayment(client, policyNumber, [1, 2], 3550n, 'UPI', signal), { status: 'success', receipt })
})

test('payment preserves server validation and requires reconciliation for an unconfirmed response', async () => {
  for (const [status, detail] of [[409, 'Installment is already paid.'], [422, 'The amount exceeds the outstanding balance.']]) {
    const client = { post: async () => { throw { response: { status, data: { detail } } } } }
    assert.deepEqual(await submitPayment(client, policyNumber, [1], 3550n, 'UPI'), {
      status: 'error', httpStatus: status, message: detail,
    })
  }

  for (const post of [
    async () => { throw new Error('Network error') },
    async () => { throw { response: { status: 504 } } },
    async () => ({ status: 201, data: { ...receipt, allocations: [] } }),
    async () => ({ status: 201, data: { ...receipt, allocations: [{}] } }),
    async () => ({ status: 201, data: { ...receipt, policyNumber: 'HDP-2026-0002' } }),
  ]) {
    let attempts = 0
    const result = await submitPayment({ post: (...args) => { attempts++; return post(...args) } }, policyNumber, [1], 3550n, 'UPI')
    assert.deepEqual(result, { status: 'uncertain' })
    assert.equal(attempts, 1)
  }
})

test('payment lookup keeps the ownership-safe not-found and invalid-response states', async () => {
  const path = `/api/policies/by-number/${policyNumber}`
  const signal = new AbortController().signal
  const client = { get: async (requested, config) => {
    assert.equal(requested, path)
    assert.equal(config.signal, signal)
    throw { response: { status: 404 } }
  } }
  const result = await readPayment(client, path, signal, data => requireResponse(data, value => Boolean(value?.policyNumber)), 'Could not load the policy.')
  assert.equal(result.status, 'error')
  assert.match(result.message, /Policy not found/)
  assert.deepEqual(await readPayment({ get: async () => ({ data: {} }) }, '/api/policies', signal,
    data => requireResponse(data, Array.isArray), 'Try again.'), {
    status: 'error', message: 'HealthDekho returned incomplete information. Try again.',
  })
})

test('premium payment views show policy totals, schedule fields, selection, and receipt allocations', async () => {
  const vite = await createServer({
    configFile: false,
    plugins: [react()],
    appType: 'custom',
    optimizeDeps: { noDiscovery: true },
    server: { middlewareMode: true, ws: false, hmr: false, watch: null },
  })
  try {
    const { PolicySummary, InstallmentSchedule, PaymentReceipt } = await vite.ssrLoadModule('/src/payments/PaymentDetails.jsx')
    const { PaymentCheckout, PaymentPolicyPicker } = await vite.ssrLoadModule('/src/payments/PaymentControls.jsx')
    const render = (Component, props) => renderToStaticMarkup(createElement(MemoryRouter, null, createElement(Component, props)))
    const policy = {
      policyNumber, policyName: 'Demo Cover', customerName: 'Demo Customer', termMonths: 12, startDate: date,
      maturityDate: '2027-11-27', totalPremiumPayable: '550.00', totalPremiumPaid: '30.00',
      totalRemainingPremiumAmount: '520.00', policyPaymentStatus: 'OVERDUE',
    }
    const coverage = { ...policy, sumInsured: '500000.00', premiumFrequency: 'MONTHLY' }
    const picker = render(PaymentPolicyPicker, { policyNumber, policies: { status: 'ready', data: { items: [coverage] } } })
    assert.match(picker, /Your policies/)
    assert.match(picker, /Demo Cover · HDP-2026-0001/)
    const summary = render(PolicySummary, { policy, coverage })
    for (const detail of [policyNumber, policy.policyName, policy.customerName, '₹550.00', '₹30.00', '₹520.00', '₹5,00,000.00', 'Monthly']) {
      assert.ok(summary.includes(detail), `Missing policy detail ${detail}`)
    }

    const schedule = ['OVERDUE', 'PAID', 'PARTIALLY_PAID', 'PENDING'].map((status, index) => ({
      installmentNumber: index + 1, paymentStatus: status, dueDate: date, gracePeriodEndDate: '2026-12-28',
      scheduledPremiumAmount: '55.00', outstandingPremium: status === 'PAID' ? '0.00' : '25.00', applicablePenalty: '5.50',
    }))
    const table = render(InstallmentSchedule, { installments: schedule, selected: [1], canSelect, disabled: false })
    for (const field of ['Due date', 'Grace period ends', 'Scheduled premium', 'Premium paid', 'Outstanding premium',
      'Applicable penalty', 'Payment status', 'Overdue', 'Paid', 'Partially Paid', 'Pending', '₹30.00', '₹5.50']) {
      assert.ok(table.includes(field), `Missing schedule field ${field}`)
    }
    assert.match(table, /<table class="data-table"/)
    assert.match(table, /aria-label="Select installment 1" checked/)
    assert.doesNotMatch(table, /aria-label="Select installment 2"/)

    const checkout = render(PaymentCheckout, { installments: [1, 3], payable: 3550n, penalties: 550n, amount: '35.50', method: '' })
    for (const label of ['₹35.50', '₹5.50', '1, 3', 'UPI', 'Debit Card', 'Credit Card', 'Net Banking']) {
      assert.ok(checkout.includes(label), `Missing checkout detail ${label}`)
    }
    const confirmation = render(PaymentReceipt, { receipt })
    for (const detail of ['TXN-DEMO-REF', '₹35.50', '₹5.50', '₹25.00', 'Overdue', 'IST', 'href="/dashboard"', 'href="/payment-history"']) {
      assert.ok(confirmation.includes(detail), `Missing receipt detail ${detail}`)
    }
  } finally {
    await vite.close()
  }
})
