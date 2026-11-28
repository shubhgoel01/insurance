import assert from 'node:assert/strict'
import { test } from 'node:test'
import { nextSelection, selectedInstallments, selectedTotal, validPolicyNumber } from '../src/payments/paymentSelection.js'

test('payment search checks the generated policy format with an expandable sequence', () => {
  for (const number of [' HDP-2026-0001 ', 'HDP-2026-10000', 'HDP-2026-123456']) {
    assert.equal(validPolicyNumber(number), true)
  }
  for (const number of ['', '1234567890', 'HDP-26-0001', 'HDP-2026-001', 'HDP-2026-000A']) {
    assert.equal(validPolicyNumber(number), false)
  }
})

test('sequential selection includes overdue and partial rows and skips paid and zero balances', () => {
  const row = (installmentNumber, paymentStatus, outstandingPremium, applicablePenalty = '0.00') =>
    ({ installmentNumber, paymentStatus, outstandingPremium, applicablePenalty })
  const schedule = [
    row(1, 'OVERDUE', '10.05', '1.01'),
    row(2, 'PAID', '0.00'),
    row(3, 'PARTIALLY_PAID', '20.00'),
    row(4, 'PENDING', '0.00'),
    row(5, 'PENDING', '30.00'),
  ]
  const through = nextSelection(schedule, null, 5)
  const chosen = selectedInstallments(schedule, through)
  assert.deepEqual(chosen.map(item => item.installmentNumber), [1, 3, 5])
  assert.equal(selectedTotal(chosen), 6106n)
  const reduced = selectedInstallments(schedule, nextSelection(schedule, through, 3))
  assert.deepEqual(reduced.map(item => item.installmentNumber), [1])
  assert.equal(selectedTotal(reduced), 1106n)
  assert.deepEqual(selectedInstallments(schedule, nextSelection(schedule, 1, 1)), [])
})
