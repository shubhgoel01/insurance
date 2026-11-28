import assert from 'node:assert/strict'
import { test } from 'node:test'
import react from '@vitejs/plugin-react'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router'
import { createServer } from 'vite'
import {
  readRecommendations, recommendationGenerationError, requestRecommendations,
} from '../src/recommendations/recommendationApi.js'
import {
  maxPreferredTermMonths, recommendationInputs, validateRecommendationInputs,
} from '../src/recommendations/recommendationInputs.js'

const requestId = '6f386085-aa52-4400-a5eb-2cfe8097dc12'
const productId = '8219ab8e-2c4b-4a5c-b498-4f820c52abcb'
const result = {
  requestId,
  calculatedAge: 34,
  recommendations: [{
    productId,
    productCode: 'FAMILY-01',
    policyName: 'Family Health Cover',
    policyType: 'HEALTH',
    termMonths: 12,
    sumInsured: 500000,
    premiumFrequency: 'QUARTERLY',
    premiumAmount: 1500.5,
    recommendationReason: 'Coverage matches the requested family plan.',
    suitability: 'Suitable for the requested term.',
    rankOrder: 1,
  }],
}

test('recommendation form rejects blank input and accepts DOB or any single meaningful preference', () => {
  const blank = recommendationInputs(new URLSearchParams({ insuranceGoals: ' \t ', preferredInsuranceType: ' ' }))
  assert.match(validateRecommendationInputs(blank).message, /at least one field/)

  for (const singleField of [
    { dateOfBirth: '1992-02-29' },
    { insuranceGoals: ' Family cover ' },
    { preferredTermMonths: '24' },
    { preferredInsuranceType: ' Health ' },
  ]) {
    assert.equal(validateRecommendationInputs(recommendationInputs(new URLSearchParams(singleField))), null)
  }
})

test('recommendation form rejects invalid whole-month terms and NUL characters', () => {
  for (const term of ['0', '-1', '1.5', 'bad', String(maxPreferredTermMonths + 1)]) {
    const inputs = recommendationInputs(new URLSearchParams({ preferredTermMonths: term, insuranceGoals: 'Cover' }))
    assert.ok(validateRecommendationInputs(inputs).errors.preferredTermMonths)
  }
  assert.equal(validateRecommendationInputs({ preferredTermMonths: maxPreferredTermMonths }), null)
  const invalid = validateRecommendationInputs({ insuranceGoals: 'Family\0cover', preferredInsuranceType: 'Heal\0th' })
  assert.deepEqual(Object.keys(invalid.errors), ['insuranceGoals', 'preferredInsuranceType'])
})

test('generation sends the established DTO and renders only the response supplied by the API', async () => {
  const signal = new AbortController().signal
  const inputs = recommendationInputs(new URLSearchParams({ dateOfBirth: '1992-02-29', preferredTermMonths: '12' }))
  const client = {
    post: async (...args) => {
      assert.deepEqual(args, ['/api/recommendations', { dateOfBirth: '1992-02-29', preferredTermMonths: 12 }, { signal }])
      return { status: 201, data: result }
    },
  }
  assert.strictEqual(await requestRecommendations(client, inputs, signal), result)
  const empty = { ...result, recommendations: [] }
  assert.strictEqual(await requestRecommendations({ post: async () => ({ status: 201, data: empty }) }, inputs, signal), empty)
  await assert.rejects(requestRecommendations({ post: async () => ({ status: 201, data: {} }) }, inputs, signal), /Unexpected recommendation response/)
})

test('generation surfaces API validation and gives distinct provider and network feedback', async () => {
  const failure = { response: { status: 400, data: {
    detail: 'Provide valid recommendation inputs.',
    errors: { preferredTermMonths: 'Preferred policy term in months must be positive.' },
  } } }
  await assert.rejects(requestRecommendations({ post: async () => { throw failure } }, {}), error => error === failure)
  assert.deepEqual(recommendationGenerationError(failure), {
    status: 'error',
    message: failure.response.data.detail,
    errors: failure.response.data.errors,
  })
  assert.match(recommendationGenerationError({ response: { status: 502 } }).message, /provider/)
  assert.match(recommendationGenerationError({ response: { status: 503 } }).message, /unavailable/)
  assert.match(recommendationGenerationError({ request: {} }).message, /connection/)
})

test('history and detail use existing read endpoints and propagate errors for the retry UI', async () => {
  const signal = new AbortController().signal
  const calls = []
  const history = [{ requestId, requestedAt: '2026-11-28T12:15:00Z', calculatedAge: 34 }]
  const detail = { ...result, requestedAt: history[0].requestedAt, insuranceGoals: 'Family cover' }
  const client = { get: async (...args) => {
    calls.push(args)
    return { data: calls.length === 1 ? history : detail }
  } }
  assert.deepEqual(await readRecommendations(client, undefined, signal), { items: history, skipped: 0 })
  assert.strictEqual(await readRecommendations(client, requestId, signal), detail)
  assert.deepEqual(calls, [
    ['/api/recommendations', { signal }],
    [`/api/recommendations/${requestId}`, { signal }],
  ])
  assert.deepEqual(await readRecommendations({ get: async () => ({ data: [] }) }, undefined, signal), { items: [], skipped: 0 })
  await assert.rejects(readRecommendations({ get: async () => ({ data: null }) }), /Unexpected recommendation response/)
  const missing = { response: { status: 404 } }
  await assert.rejects(readRecommendations({ get: async () => { throw missing } }, requestId), error => error === missing)
})

test('form renders the profile DOB, keyboard-accessible field errors and the pending state', async () => {
  const vite = await createRenderServer()
  try {
    const { default: RecommendationForm } = await vite.ssrLoadModule('/src/recommendations/RecommendationForm.jsx')
    const render = result => renderToStaticMarkup(createElement(RecommendationForm, {
      profile: { status: 'ready', data: { dateOfBirth: '1992-02-29' } }, result,
    }))
    const html = render({
      status: 'error', message: 'Provide valid recommendation inputs.', errors: { preferredTermMonths: 'Use a whole number.' },
    })
    assert.match(html, /<input[^>]*id="dateOfBirth"[^>]*value="1992-02-29"/)
    assert.match(html, /role="alert"/)
    assert.ok(html.includes('Provide valid recommendation inputs.'))
    assert.match(html, /aria-describedby="preferredTermMonths-error"/)
    assert.match(html, /id="preferredTermMonths-error"[^>]*>Use a whole number\./)
    const pending = render({ status: 'loading' })
    assert.match(pending, /aria-busy="true"/)
    assert.match(pending, /<fieldset[^>]*disabled=""/)
  } finally {
    await vite.close()
  }
})

test('recommendation results retain every assessment field and the same registration route on narrow screens', async () => {
  const vite = await createRenderServer()
  try {
    const { default: RecommendationResults } = await vite.ssrLoadModule('/src/recommendations/RecommendationResults.jsx')
    const render = recommendations => renderToStaticMarkup(createElement(MemoryRouter, null,
      createElement(RecommendationResults, { labelledBy: 'results', recommendations })))
    const html = render(result.recommendations)
    assert.deepEqual(Array.from(html.matchAll(/<th scope="col"[^>]*>(.*?)<\/th>/g), ([, label]) => label), [
      'Product Code', 'Rank', 'Policy Name', 'Policy Type', 'Policy Term', 'Sum Insured',
      'Premium Frequency', 'Premium Amount per Installment', 'Recommendation Reason', 'Suitability', 'Action',
    ])
    for (const value of ['FAMILY-01', 'Family Health Cover', '12 months', '₹5,00,000.00', '₹1,500.50',
      result.recommendations[0].recommendationReason, result.recommendations[0].suitability]) {
      assert.ok(html.includes(value))
    }
    assert.ok(html.includes(`href="/policies/register?productId=${productId}"`))
    assert.match(html, /aria-describedby="results-scroll-hint"/)
    assert.doesNotMatch(html, /data-table--stacked/)
    assert.match(render([]), /No products were recommended/)
  } finally {
    await vite.close()
  }
})

function createRenderServer() {
  return createServer({
    configFile: false,
    plugins: [react()],
    appType: 'custom',
    optimizeDeps: { noDiscovery: true },
    server: { middlewareMode: true, ws: false, hmr: false, watch: null },
  })
}
