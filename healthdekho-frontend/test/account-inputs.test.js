import assert from 'node:assert/strict'
import { test } from 'node:test'
import { inspectRegistrationPassword, loginPasswordError } from '../src/auth/passwordRules.js'
import { registrationEmailError, registrationPhoneError } from '../src/auth/registrationRules.js'
import { recommendationInputs } from '../src/recommendations/recommendationInputs.js'

test('registration email requires a valid local part and full domain', () => {
  for (const email of [
    'test@gmail.com', 'test@gmail.in', 'test@gmail.co.in', 'test@example.org',
    'first.last+tag@sub-domain.example.travel', 'test@example.xn--p1ai',
  ]) {
    assert.equal(registrationEmailError(email), '', email)
  }
  for (const email of ['', 'test@gmail', 'test@gmail.c', 'test@gmail.1n', 'test@gmail.',
    'test@-gmail.com', 'test..name@gmail.com', 'test @example.org', 'test@example.org\n']) {
    assert.ok(registrationEmailError(email), email)
  }
})

test('registration phone requires an Indian mobile number with optional +91', () => {
  for (const phone of ['9876543210', '+919876543210', '6123456789']) {
    assert.equal(registrationPhoneError(phone), '', phone)
  }
  for (const phone of ['', '   ', '987654321', '98765432101', '987654321a',
    '+929876543210', '+91 9876543210', '1234567890', '9876543210\n']) {
    assert.ok(registrationPhoneError(phone), phone)
  }
})

test('each password requirement independently contributes twenty percent', () => {
  for (const [password, unmet] of [
    ['Abc1!aa', '8 to 16 characters'],
    ['Abcdefghijklmno1!', '8 to 16 characters'],
    ['abcdef1!', 'An uppercase letter'],
    ['ABCDEF1!', 'A lowercase letter'],
    ['Abcdefg!', 'A digit'],
    ['Abcdef12', 'A special character'],
    ['Abcdef1 ', 'A special character'],
  ]) {
    const feedback = inspectRegistrationPassword(password)
    assert.deepEqual(feedback.requirements.filter(rule => !rule.met).map(rule => rule.label), [unmet])
    assert.equal(feedback.percent, 80)
    assert.equal(feedback.valid, false)
  }
})

test('password rating reflects the number of met requirements and counts Unicode code points', () => {
  for (const [password, percent, rating] of [
    ['', 0, 'Weak'],
    ['a', 20, 'Weak'],
    ['Aa', 40, 'Weak'],
    ['Aa1', 60, 'Fair'],
    ['Aa1!', 80, 'Good'],
    ['Abcdef1!', 100, 'Strong'],
    ['Abcdefghijklmn1!', 100, 'Strong'],
    ['Éa٣' + '🤝'.repeat(13), 100, 'Strong'],
    ['Éa٣' + '🤝'.repeat(4), 80, 'Good'],
  ]) {
    const feedback = inspectRegistrationPassword(password)
    assert.equal(feedback.requirements.length, 5)
    assert.equal(feedback.percent, percent)
    assert.equal(feedback.rating, rating)
    assert.equal(feedback.valid, percent === 100)
  }
})

test('legacy sign-in passwords still use the original blank and UTF-8 byte rules', () => {
  assert.ok(loginPasswordError(' \t\u001f'))
  assert.equal(loginPasswordError('\u00a0'), '')
  assert.equal(loginPasswordError('\u00e9'.repeat(36)), '')
  assert.ok(loginPasswordError('\u00e9'.repeat(36) + 'a'))
  assert.equal(loginPasswordError('short'), '')
})

test('recommendation inputs omit blank fields and accept each field by itself', () => {
  const inputs = new URLSearchParams({
    dateOfBirth: '', insuranceGoals: ' \t', preferredTermMonths: '', preferredInsuranceType: '   ',
  })
  assert.deepEqual(recommendationInputs(inputs), {})
  for (const [key, value, expected] of [
    ['dateOfBirth', '1990-01-01', '1990-01-01'],
    ['insuranceGoals', '  Family cover ', 'Family cover'],
    ['preferredTermMonths', '12', 12],
    ['preferredInsuranceType', ' Health ', 'Health'],
  ]) {
    inputs.set(key, value)
    assert.deepEqual(recommendationInputs(inputs), { [key]: expected })
    inputs.set(key, '')
  }
})
