import assert from 'node:assert/strict'
import { test } from 'node:test'
import react from '@vitejs/plugin-react'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router'
import { createServer } from 'vite'
import { readProducts } from '../src/api/insuranceReads.js'
import {
  kolkataToday, readRegisteredSchedule, requestedProduct, startDateIssue, submitRegistration,
} from '../src/registration/registrationApi.js'
import { ageOnStartDate, catalogCommitment } from '../src/registration/registrationPreview.js'

const productId = 'af67b0a3-d871-45d6-9f13-d9ad62e40571'
const startDate = '2026-11-28'
const receipt = {
  policyNumber: 'HDP-2026-0101',
  policyName: 'Demo Standard Cover',
  startDate,
  maturityDate: '2027-11-27',
  premiumFrequency: 'QUARTERLY',
  premiumAmount: '1050.25',
  totalPremiumPayable: '4201.00',
  installmentCount: 4,
  message: 'Policy registered successfully.',
}

test('registration preselects only a single valid product ID and normalizes its case', () => {
  assert.deepEqual(requestedProduct(new URLSearchParams({ productId: productId.toUpperCase() })), { productId, invalid: false })
  assert.deepEqual(requestedProduct(new URLSearchParams()), { productId: '', invalid: false })
  for (const query of ['productId=', 'productId=not-a-uuid', `productId=${productId}&productId=${productId}`]) {
    assert.deepEqual(requestedProduct(new URLSearchParams(query)), { productId: '', invalid: true })
  }
})

test('start date validation uses the India Standard Time calendar and rejects past and invalid dates', () => {
  assert.equal(kolkataToday(new Date('2026-11-27T18:29:59Z')), '2026-11-27')
  assert.equal(kolkataToday(new Date('2026-11-27T18:30:00Z')), startDate)
  assert.match(startDateIssue('', startDate), /Choose/)
  assert.match(startDateIssue('2026-11-27', startDate), /past/)
  assert.match(startDateIssue('2027-02-29', startDate), /valid/)
  assert.match(startDateIssue('28/11/2026', startDate), /valid/)
  assert.equal(startDateIssue(startDate, startDate), '')
  assert.equal(startDateIssue('2028-02-29', startDate), '')
})

test('age at policy start follows elapsed calendar years, including leap-day birthdays', () => {
  assert.equal(ageOnStartDate('2000-12-01', '2026-11-30'), 25)
  assert.equal(ageOnStartDate('2000-12-01', '2026-12-01'), 26)
  assert.equal(ageOnStartDate('2000-02-29', '2026-02-28'), 25)
  assert.equal(ageOnStartDate('2000-02-29', '2026-03-01'), 26)
  for (const [dob, date] of [['', startDate], ['2000-02-30', startDate], ['2027-01-01', startDate], ['1990-01-01', '']]) {
    assert.equal(ageOnStartDate(dob, date), null)
  }
})

test('catalog estimate uses the supported cadence and exact paise arithmetic', () => {
  for (const [termMonths, premiumFrequency, monthsBetween, installmentCount, indicativeTotal] of [
    [6, 'MONTHLY', 1, 6, '6301.50'],
    [12, 'QUARTERLY', 3, 4, '4201.00'],
    [18, 'HALF_YEARLY', 6, 3, '3150.75'],
    [24, 'YEARLY', 12, 2, '2100.50'],
  ]) {
    assert.deepEqual(catalogCommitment({ termMonths, premiumFrequency, premiumAmount: '1050.25' }), {
      monthsBetween, installmentCount, indicativeTotal,
    })
  }
  assert.equal(catalogCommitment({
    termMonths: 18, premiumFrequency: 'HALF_YEARLY', premiumAmount: '90071992547409.91',
  }).indicativeTotal, '270215977642229.73')
})

test('catalog estimates are withheld when term, cadence, or premium data cannot support them', () => {
  const product = { termMonths: 12, premiumFrequency: 'YEARLY', premiumAmount: '11000.00' }
  const unavailable = { monthsBetween: null, installmentCount: null, indicativeTotal: null }
  for (const fields of [{ termMonths: 18 }, { termMonths: 0 }, { termMonths: 12.5 }, { premiumFrequency: 'WEEKLY' }]) {
    assert.deepEqual(catalogCommitment({ ...product, ...fields }), unavailable)
  }
  for (const premiumAmount of [undefined, '-100', '1050.251', '0.00']) {
    assert.deepEqual(catalogCommitment({ ...product, premiumAmount }), {
      monthsBetween: 12, installmentCount: 1, indicativeTotal: null,
    })
  }
})

test('confirmation submits only the two request fields and uses the exact server receipt', async () => {
  const signal = new AbortController().signal
  const client = { post: async (path, body, config) => {
    assert.equal(path, '/api/policies')
    assert.deepEqual(body, { productId, startDate })
    assert.equal(config.signal, signal)
    const amounts = config.transformResponse[0]('{"premiumAmount":99999999999999999.99,"totalPremiumPayable":99999999999999999.99}')
    assert.deepEqual(amounts, { premiumAmount: '99999999999999999.99', totalPremiumPayable: '99999999999999999.99' })
    return { status: 201, data: receipt }
  } }
  assert.deepEqual(await submitRegistration(client, { productId, startDate, customerId: 'unused' }, signal), {
    status: 'success', data: receipt,
  })
})

test('registration reports server errors and never retries an uncertain response', async () => {
  const request = { productId, startDate }
  for (const [status, message] of [
    [400, 'Customer does not meet the entry-age limits.'],
    [409, 'You already have a policy for this product.'],
    [500, 'Policy registration could not be completed.'],
  ]) {
    const client = { post: async () => { throw { response: { status, data: { message } } } } }
    assert.deepEqual(await submitRegistration(client, request), { status: 'error', httpStatus: status, message })
  }

  let attempts = 0
  const network = { post: async () => { attempts++; throw new Error('Network error') } }
  const outcome = await submitRegistration(network, request)
  assert.equal(attempts, 1)
  assert.equal(outcome.status, 'uncertain')
  assert.match(outcome.message, /Check My Policies/)
  for (const reply of [{ status: 201, data: {} }, { status: 200, data: receipt }]) {
    assert.equal((await submitRegistration({ post: async () => reply }, request)).status, 'uncertain')
  }
})

test('catalog and installment schedule use the existing read endpoints', async () => {
  const signal = new AbortController().signal
  const calls = []
  const client = { get: async (path, config) => {
    calls.push([path, config.signal])
    return { data: [] }
  } }
  assert.deepEqual(await readProducts(client, undefined, signal), { items: [], skipped: 0 })
  assert.deepEqual(await readRegisteredSchedule(client, receipt.policyNumber, signal), { items: [], skipped: 0 })
  assert.deepEqual(calls, [
    ['/api/products/available', signal],
    [`/api/policies/by-number/${receipt.policyNumber}/installments`, signal],
  ])
  await assert.rejects(readRegisteredSchedule({ get: async () => ({ data: {} }) }, receipt.policyNumber), /Unexpected API response/)
})

async function withRegistrationModules(run) {
  const vite = await createServer({
    configFile: false,
    plugins: [react()],
    appType: 'custom',
    optimizeDeps: { noDiscovery: true },
    server: { middlewareMode: true, ws: false, hmr: false, watch: null },
  })
  try {
    await run(vite)
  } finally {
    await vite.close()
  }
}

test('all registration steps distinguish catalog availability and estimates from server verification', () => (
  withRegistrationModules(async vite => {
    const { default: RegistrationStep } = await vite.ssrLoadModule('/src/registration/RegistrationStep.jsx')
    const product = {
      productId, policyName: 'Demo Yearly Cover', productCode: 'YEAR-01', policyType: 'LIFE',
      termMonths: 24, premiumFrequency: 'YEARLY', premiumAmount: '11000.00', sumInsured: '500000.00',
    }
    const customer = { fullName: 'Demo Customer', dateOfBirth: '1990-12-15', email: 'customer@example.com', phone: '1234567890' }
    const renderStep = (step, overrides) => renderToStaticMarkup(createElement(RegistrationStep, {
      step, product, customer, startDate: '2090-12-14', ...overrides,
    }))

    const details = renderStep(0)
    for (const value of ['Eligibility &amp; Policy Checks', 'Server verification pending', 'Listed as available', 'already registered',
      'Age on the start date', '99 years', 'limits aren’t in the catalog', '24 months · Yearly']) {
      assert.ok(details.includes(value), `Expected policy check ${value}`)
    }
    assert.match(renderStep(0, { startDate: '2090-12-15' }), /100 years/)
    assert.match(renderStep(0, { startDate: '' }), /Age on the start date<\/h4><strong>Unavailable/)
    assert.match(renderStep(0, { product: undefined }), /Choose an available product to see the policy checks/)

    const installments = renderStep(1)
    for (const value of ['Premium commitment', '₹11,000.00', '₹22,000.00', '₹5,00,000.00', '24 months', 'Yearly',
      'Expected installments', 'Every 12 months', 'Installment 1', 'Installment 2', 'after successful registration']) {
      assert.ok(installments.includes(value), `Expected catalog commitment detail ${value}`)
    }
    assert.doesNotMatch(installments, /<table|Due date|Payment status|Maturity date|Penalty/)

    const monthly = renderStep(1, { product: { ...product, termMonths: 6, premiumFrequency: 'MONTHLY' } })
    assert.match(monthly, /Every 1 month/)
    assert.match(monthly, /3 more installments/)
    assert.match(monthly, /Installment 6/)
    const unsupported = renderStep(1, { product: { ...product, termMonths: 18 } })
    assert.match(unsupported, /Indicative total premium<\/dt><dd>Unavailable/)
    assert.doesNotMatch(unsupported, /Expected installment sequence/)

    const review = renderStep(2)
    for (const value of [customer.fullName, product.policyName, 'Eligibility summary', 'Start date', '14 Dec 2090',
      'Expected installments', 'Indicative total premium', '₹22,000.00', '₹5,00,000.00', 'after successful registration']) {
      assert.ok(review.includes(value), `Expected review detail ${value}`)
    }
  })
))

test('confirmation displays the returned policy number, totals, and payment handoff', () => (
  withRegistrationModules(async vite => {
    const { default: RegistrationConfirmation } = await vite.ssrLoadModule('/src/registration/RegistrationConfirmation.jsx')
    const html = renderToStaticMarkup(createElement(MemoryRouter, null, createElement(RegistrationConfirmation, { policy: receipt })))
    for (const value of [receipt.policyNumber, receipt.policyName, receipt.message, '27 Nov 2027', '₹4,201.00', 'Installment count']) {
      assert.ok(html.includes(value), `Expected returned detail ${value}`)
    }
    assert.ok(html.includes(`href="/payments?policyNumber=${receipt.policyNumber}"`))
    assert.ok(html.includes('Loading your installment schedule'))
  })
))
