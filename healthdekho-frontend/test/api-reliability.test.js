import assert from 'node:assert/strict'
import { test } from 'node:test'
import { readPolicies, readProducts, readProfile } from '../src/api/insuranceReads.js'
import { isRequestTimeout, requestTimeout, resolveRead } from '../src/api/requestFeedback.js'
import { InvalidResponseError } from '../src/api/responseValidation.js'
import { requestAccountRegistration } from '../src/auth/authApi.js'
import { readCustomerPaymentHistory } from '../src/payments/customerPaymentHistory.js'
import { readPayment, submitPayment } from '../src/payments/paymentApi.js'
import { validateInstallments } from '../src/payments/paymentResponses.js'
import { readRecommendations, requestRecommendations } from '../src/recommendations/recommendationApi.js'
import { submitRegistration } from '../src/registration/registrationApi.js'

const id = 'af67b0a3-d871-45d6-9f13-d9ad62e40571'
const productId = id
const policyNumber = 'HDP-2026-0101'
const startDate = '2026-11-28'
const instant = '2026-11-28T12:15:00.123456Z'
const get = data => ({ get: async () => ({ data }) })
const post = (status, data) => ({ post: async () => ({ status, data }) })
const product = {
  productId, productCode: 'COVER-01', policyName: 'Test Cover', policyType: 'HEALTH',
  termMonths: 12, sumInsured: '12500.00', premiumFrequency: 'MONTHLY', premiumAmount: '25.50',
}
const policy = { ...product, policyNumber, startDate, maturityDate: '2027-11-27', policyStatus: 'ACTIVE' }
const profile = { fullName: 'Test Customer', dateOfBirth: '1992-02-29', email: 'customer@example.com', phone: null }
const installment = {
  installmentNumber: 1, dueDate: startDate, gracePeriodEndDate: '2026-12-28', paymentStatus: 'PAID',
  scheduledPremiumAmount: '25.50', outstandingPremium: '0.00', applicablePenalty: 0,
}
const transaction = {
  policyNumber, paymentDate: startDate, amountPaid: '25.50', penaltyAmount: 0,
  transactionReference: 'TEST-01', paymentMethod: 'UPI',
}
const paymentReceipt = {
  policyNumber, paymentDate: startDate, createdAt: instant, paymentMethod: 'UPI',
  totalAmountPaid: '25.50', policyPaymentStatus: 'FULLY_PAID',
  allocations: [{
    installmentNumber: 1, transactionReference: transaction.transactionReference, amountPaid: '25.50',
    penaltyAmount: '0.00', premiumApplied: '25.50', cumulativePremiumPaid: '25.50', outstandingPremium: 0,
    paymentStatus: 'PAID',
  }],
}
const registeredPolicy = { ...policy, totalPremiumPayable: '306.00', installmentCount: 12 }

test('product and policy lists keep valid records, skip invalid or duplicate rows, and reject unusable lists', async () => {
  const zeroPremium = { ...product, premiumAmount: 0 }
  assert.deepEqual(await readProducts(get([null, zeroPremium, { ...product }, { ...product, productId: 'bad', termMonths: '12' }])), {
    items: [zeroPremium], skipped: 3,
  })
  assert.deepEqual(await readPolicies(get([{}, { ...policy, startDate: '2026-02-30' }, policy])), {
    items: [policy], skipped: 2,
  })
  assert.deepEqual(await readPolicies(get([])), { items: [], skipped: 0 })
  for (const value of [null, undefined, {}, '[]', [{ ...policy, sumInsured: [] }]]) {
    await assert.rejects(readPolicies(get(value)), InvalidResponseError)
  }
})

test('profile checks required fields and accepts a nullable or omitted phone', async () => {
  for (const value of [profile, { ...profile, phone: undefined }, { ...profile, phone: '9876543210' }]) {
    assert.strictEqual(await readProfile(get(value)), value)
  }
  for (const value of [null, [], {}, { ...profile, fullName: {} }, { ...profile, dateOfBirth: '1992-02-30' },
    { ...profile, email: '' }, { ...profile, phone: 9876543210 }]) {
    await assert.rejects(readProfile(get(value)), InvalidResponseError)
  }
})

test('recommendations validate their envelope, keep valid rows and allow optional saved fields to be null', async () => {
  const row = { ...product, recommendationReason: 'Matches the goal.', suitability: 'Suitable', rankOrder: 1 }
  const response = { requestId: id, calculatedAge: 0, recommendations: [row, {}, null] }
  assert.deepEqual(await requestRecommendations(post(201, response), {}), {
    ...response, recommendations: [row], skipped: 2,
  })
  for (const client of [post(204), post(200, response), post(201, { ...response, requestId: undefined }),
    post(201, { ...response, recommendations: [null] })]) {
    await assert.rejects(requestRecommendations(client, {}), InvalidResponseError)
  }
  const detail = {
    ...response, recommendations: [], requestedAt: instant, insuranceGoals: null, preferredTermMonths: null,
    preferredInsuranceType: null, modelName: null, modelVersion: null, promptVersion: null,
  }
  assert.strictEqual(await readRecommendations(get(detail), id), detail)
  await assert.rejects(readRecommendations(get({ ...detail, requestedAt: 'invalid' }), id), InvalidResponseError)
  const history = { requestId: id, requestedAt: instant, calculatedAge: 0 }
  assert.deepEqual(await readRecommendations(get([history, { ...history, requestedAt: null }])), {
    items: [history], skipped: 1,
  })
})

test('history can skip incomplete transactions, while payment selection requires the full validated schedule', async () => {
  const page = { page: 0, size: 20, hasNext: false, items: [transaction, { ...transaction, paymentDate: null }, {}] }
  assert.deepEqual(await readCustomerPaymentHistory(get(page), 0), { ...page, items: [transaction], skipped: 2 })
  await assert.rejects(readCustomerPaymentHistory(get({ ...page, items: [null] }), 0), InvalidResponseError)
  const rows = [installment, { ...installment, installmentNumber: 2, outstandingPremium: null }]
  assert.deepEqual(validateInstallments(rows, false), { items: [installment], skipped: 1 })
  assert.throws(() => validateInstallments(rows), InvalidResponseError)
  assert.throws(() => validateInstallments([installment, installment]), InvalidResponseError)
})

test('account creation and policy registration confirm only the expected successful response', async () => {
  const account = { ...profile, customerId: id, phone: '9876543210', customerStatus: 'ACTIVE' }
  assert.deepEqual(await requestAccountRegistration(post(201, account), {}), { status: 'success' })
  for (const client of [post(204), post(200, account), post(201, {}), post(201, { ...account, customerId: null })]) {
    assert.deepEqual(await requestAccountRegistration(client, {}), { status: 'uncertain' })
  }
  const request = { productId, startDate }
  assert.deepEqual(await submitRegistration(post(201, registeredPolicy), request), {
    status: 'success', data: registeredPolicy,
  })
  for (const data of [{ policyNumber }, { ...registeredPolicy, installmentCount: undefined },
    { ...registeredPolicy, startDate: '2026-11-29' }, { ...registeredPolicy, premiumAmount: {} }]) {
    const outcome = await submitRegistration(post(201, data), request)
    assert.equal(outcome.status, 'uncertain')
    assert.match(outcome.message, /Check My Policies/)
  }
})

test('payment requires complete nonempty allocations for the submitted policy and method', async () => {
  const submit = (status, data) => submitPayment(post(status, data), policyNumber, [1, 2], 2550n, 'UPI')
  assert.deepEqual(await submit(201, paymentReceipt), { status: 'success', receipt: paymentReceipt })
  const allocation = paymentReceipt.allocations[0]
  for (const data of [
    undefined, { policyNumber, allocations: [allocation] }, { ...paymentReceipt, allocations: [] },
    { ...paymentReceipt, createdAt: null }, { ...paymentReceipt, paymentMethod: 'CREDIT_CARD' },
    { ...paymentReceipt, allocations: [{ ...allocation, transactionReference: '' }] },
    { ...paymentReceipt, allocations: [{ ...allocation, outstandingPremium: null }] },
    { ...paymentReceipt, allocations: [{ ...allocation, installmentNumber: 3 }] },
    { ...paymentReceipt, allocations: [allocation, { ...allocation, installmentNumber: 2 }] },
  ]) {
    assert.deepEqual(await submit(201, data), { status: 'uncertain' })
  }
  assert.deepEqual(await submit(200, paymentReceipt), { status: 'uncertain' })
})

test('a read timeout settles into an error, and an explicit retry can recover', async () => {
  assert.equal(requestTimeout(undefined), 30000)
  assert.equal(requestTimeout('4500'), 4500)
  for (const value of [0, -1, 'no timeout', '3.14', '2147483648', [1]]) assert.equal(requestTimeout(value), 30000)
  for (const code of ['ECONNABORTED', 'ETIMEDOUT']) assert.equal(isRequestTimeout({ code }), true)
  assert.equal(isRequestTimeout({ code: 'ERR_CANCELED' }), false)

  const signal = new AbortController().signal
  let attempts = 0
  const load = async () => {
    attempts++
    if (attempts === 1) throw { code: 'ECONNABORTED' }
    return profile
  }
  const failure = await resolveRead(load, signal, 'Could not load the profile.')
  assert.equal(failure.status, 'error')
  assert.equal(failure.timedOut, true)
  assert.match(failure.message, /timed out/)
  assert.equal(attempts, 1)
  assert.deepEqual(await resolveRead(load, signal, 'Could not load the profile.'), { status: 'ready', data: profile })
  assert.equal(attempts, 2)
  const paymentTimeout = await readPayment({ get: async () => { throw { code: 'ETIMEDOUT' } } },
    '/api/policies', signal, validateInstallments, 'Could not load installments.')
  assert.deepEqual(paymentTimeout, { status: 'error', message: 'The request timed out. Try again.' })
})

test('cancelled reads discard late success and failure responses', async () => {
  for (const settle of ['resolve', 'reject']) {
    const controller = new AbortController()
    let finish
    const outcome = resolveRead(() => new Promise((resolve, reject) => {
      finish = settle === 'resolve' ? resolve : reject
    }), controller.signal, 'Could not load the profile.')
    controller.abort()
    finish(profile)
    assert.equal(await outcome, null)
  }
})

test('mutation timeouts and ambiguous responses do not issue a second submission', async () => {
  const operations = [
    client => requestAccountRegistration(client, {}),
    client => submitRegistration(client, { productId, startDate }),
    client => submitPayment(client, policyNumber, [1], 2550n, 'UPI'),
  ]
  for (const run of operations) {
    for (const attempt of [
      async () => { throw { code: 'ECONNABORTED' } },
      async () => { throw { response: { status: 408, data: {} } } },
      async () => ({ status: 201, data: {} }),
    ]) {
      let calls = 0
      const result = await run({ post: () => { calls++; return attempt() } })
      assert.equal(result.status, 'uncertain')
      assert.equal(calls, 1)
    }
  }
})
