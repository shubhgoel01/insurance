import assert from 'node:assert/strict'
import test from 'node:test'
import {
  emptyCriteria, matchingPolicies, policySearchCriteria, readSearchDetails, validatePolicySearch,
} from '../src/policy-search/policySearch.js'

const customer = { fullName: 'Aditi Mehra', dateOfBirth: '1991-06-15' }
const policies = [{ policyNumber: 'HDP-2026-0001' }, { policyNumber: 'HDP-2026-0002' }]

test('policy search accepts and normalizes the three supported search combinations', () => {
  const name = policySearchCriteria({ ...emptyCriteria, customerName: '  Aditi ' })
  const number = policySearchCriteria({ ...emptyCriteria, policyNumber: ' hdp-2026-0001 ' })
  const numberAndDob = { ...number, dateOfBirth: customer.dateOfBirth }
  assert.deepEqual(name, { ...emptyCriteria, customerName: 'Aditi' })
  assert.equal(number.policyNumber, 'HDP-2026-0001')
  for (const criteria of [name, number, numberAndDob]) assert.deepEqual(validatePolicySearch(criteria), {})
})

test('policy search rejects empty, conflicting and invalid criteria', () => {
  const number = { ...emptyCriteria, policyNumber: policies[0].policyNumber }
  assert.ok(validatePolicySearch(emptyCriteria).form)
  assert.ok(validatePolicySearch({ ...number, customerName: customer.fullName }).form)
  assert.ok(validatePolicySearch({ ...number, policyNumber: '0001' }).policyNumber)
  assert.ok(validatePolicySearch({ ...emptyCriteria, dateOfBirth: customer.dateOfBirth }).policyNumber)
  assert.ok(validatePolicySearch({ ...number, dateOfBirth: '1991-02-30' }).dateOfBirth)
  assert.ok(validatePolicySearch({ ...number, dateOfBirth: '2026-12-01' }, '2026-11-29').dateOfBirth)
})

test('policy search matches only the current customer and exact policy numbers and birth dates', () => {
  const number = { ...emptyCriteria, policyNumber: policies[1].policyNumber }
  assert.deepEqual(matchingPolicies(policies, customer, { ...emptyCriteria, customerName: 'mehra' }), policies)
  assert.deepEqual(matchingPolicies(policies, customer, { ...emptyCriteria, customerName: 'Other Customer' }), [])
  assert.deepEqual(matchingPolicies(policies, customer, number), [policies[1]])
  assert.deepEqual(matchingPolicies(policies, customer, { ...number, dateOfBirth: customer.dateOfBirth }), [policies[1]])
  assert.deepEqual(matchingPolicies(policies, customer, { ...number, dateOfBirth: '1991-06-16' }), [])
  assert.deepEqual(matchingPolicies(policies, customer, { ...number, policyNumber: 'HDP-2026-9999' }), [])
})

test('payment details retain valid zero values and isolate invalid results within the requested page', async () => {
  const [first, second] = policies.map(policy => policy.policyNumber)
  const signal = new AbortController().signal
  const requests = []
  const detail = {
    policyNumber: first, customerName: customer.fullName, policyName: 'Health plan',
    termMonths: 24, startDate: '2026-11-29', maturityDate: '2028-11-29',
    totalPremiumPayable: '22000.00', totalPremiumPaid: 0,
    totalRemainingPremiumAmount: '22000.00', policyPaymentStatus: 'UNPAID',
  }
  const client = {
    async get(path, options) {
      assert.equal(options.signal, signal)
      requests.push(path)
      return { data: detail }
    },
  }
  const result = await readSearchDetails(client, [first, second].join('|'), signal)
  assert.deepEqual(requests, policies.map(({ policyNumber }) => '/api/policies/by-number/' + policyNumber))
  assert.equal(result[first].data.totalPremiumPaid, 0)
  assert.equal(result[first].data.totalRemainingPremiumAmount, '22000.00')
  assert.equal(result[second].status, 'error')
})
