import assert from 'node:assert/strict'
import { test } from 'node:test'
import react from '@vitejs/plugin-react'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router'
import { createServer } from 'vite'
import { helpTopics, searchFaqs } from '../src/help/helpFaqs.js'

const matchIds = (query, topic = '') => searchFaqs(query, topic).map(entry => entry.id)

test('FAQ search matches questions and answer terms and combines with a category', () => {
  assert.deepEqual(matchIds('  GRACE period  ', 'payments'), ['penalty'])
  assert.deepEqual(matchIds('start date', 'registration'), ['register', 'start-date'])
  assert.deepEqual(matchIds('India Standard Time', 'registration'), ['start-date'])
  assert.deepEqual(matchIds('login', 'account'), ['sign-in'])
  assert.deepEqual(matchIds("can't be confirmed"), ['unconfirmed-payment'])
})

test('FAQ categories cover the catalog and unrelated searches return no matches', () => {
  const allIds = matchIds('')
  assert.equal(new Set(allIds).size, allIds.length)
  assert.equal(helpTopics.reduce((count, { id }) => count + matchIds('', id).length, 0), allIds.length)
  assert.deepEqual(matchIds('installment', 'account'), [])
  assert.deepEqual(matchIds('xyz-nonmatching-query'), [])
})

test('the Help page renders labelled native disclosures and links to the existing workflows', async () => {
  const vite = await createServer({
    configFile: false,
    cacheDir: 'node_modules/.vite-help-test',
    plugins: [react()],
    appType: 'custom',
    optimizeDeps: { noDiscovery: true },
    server: { middlewareMode: true, ws: false, hmr: false, watch: null },
  })
  try {
    const { default: HelpPage } = await vite.ssrLoadModule('/src/help/HelpPage.jsx')
    const html = renderToStaticMarkup(createElement(MemoryRouter, null, createElement(HelpPage)))
    assert.match(html, /<label for="help-search">Search questions<\/label>/)
    assert.match(html, /<details class="help-question"><summary>/)
    assert.match(html, /aria-pressed="true" aria-controls="help-faq-list">All topics/)
    for (const path of ['/products', '/recommendations', '/policies/register', '/payments', '/payment-history', '/profile']) {
      assert.ok(html.includes(`href="${path}"`), `Expected quick link for ${path}`)
    }
    assert.match(html, /Facing a problem\? Get a response within 24 hours\./)
    assert.match(html, /aria-describedby="help-ticket-status" disabled="">Raise a ticket<\/button>/)
    assert.doesNotMatch(html, /mailto:|tel:|<form/)
  } finally {
    await vite.close()
  }
})
