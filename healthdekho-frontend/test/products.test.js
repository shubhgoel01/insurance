import assert from 'node:assert/strict'
import { test } from 'node:test'
import react from '@vitejs/plugin-react'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router'
import { createServer } from 'vite'
import { filterProducts, productFilterOptions } from '../src/products/productFilters.js'

const products = [
  {
    productId: 'af67b0a3-d871-45d6-9f13-d9ad62e40571',
    productCode: 'H-COVER',
    policyName: 'Family Health Cover',
    policyType: 'HEALTH',
    termMonths: 12,
    sumInsured: 500000,
    premiumFrequency: 'HALF_YEARLY',
    premiumAmount: 1500.5,
  },
  {
    productId: '7115f2a2-d859-43a0-8557-4e11435ad988',
    productCode: 'H-PLUS',
    policyName: 'Health Plus',
    policyType: 'HEALTH',
    termMonths: 24,
    sumInsured: 750000,
    premiumFrequency: 'MONTHLY',
    premiumAmount: 850,
  },
  {
    productId: '7a63a303-9b92-4082-be9e-4d0354314325',
    productCode: 'TR-COVER',
    policyName: 'Travel Cover',
    policyType: 'TRAVEL',
    termMonths: 6,
    sumInsured: 300000,
    premiumFrequency: 'MONTHLY',
    premiumAmount: 400,
  },
]

const defaults = { search: '', policyType: '', premiumFrequency: '' }

test('catalog search matches trimmed case-insensitive product codes and policy names', () => {
  assert.deepEqual(filterProducts(products, { ...defaults, search: '  h-PlUs  ' }), [products[1]])
  assert.deepEqual(filterProducts(products, { ...defaults, search: 'health cover' }), [products[0]])
  assert.deepEqual(filterProducts(products, { ...defaults, search: 'missing' }), [])
})

test('catalog filters use the returned values and combine with search', () => {
  assert.deepEqual(productFilterOptions(products, 'policyType'), ['HEALTH', 'TRAVEL'])
  assert.deepEqual(productFilterOptions(products, 'premiumFrequency'), ['HALF_YEARLY', 'MONTHLY'])
  assert.deepEqual(filterProducts(products, { search: 'health', policyType: 'HEALTH', premiumFrequency: 'MONTHLY' }), [products[1]])
  assert.deepEqual(filterProducts(products, { search: 'health', policyType: 'TRAVEL', premiumFrequency: 'MONTHLY' }), [])
  assert.deepEqual(filterProducts(products, defaults), products)
})

test('catalog renders the assessment columns, formatted values, and a product-specific registration link per row', async () => {
  const vite = await createServer({
    configFile: false,
    plugins: [react()],
    appType: 'custom',
    optimizeDeps: { noDiscovery: true },
    server: { middlewareMode: true, ws: false, hmr: false, watch: null },
  })

  try {
    const { default: ProductsTable } = await vite.ssrLoadModule('/src/products/ProductsTable.jsx')
    const html = renderToStaticMarkup(createElement(MemoryRouter, null, createElement(ProductsTable, { rows: products })))
    const headings = Array.from(html.matchAll(/<th scope="col"[^>]*>(.*?)<\/th>/g), ([, heading]) => heading.replace(/<[^>]+>/g, ''))

    assert.deepEqual(headings, [
      'Product Code', 'Policy Name', 'Policy Type', 'Policy Term', 'Sum Insured',
      'Premium Frequency', 'Premium Amount per installment', 'Action',
    ])
    for (const value of ['Family Health Cover', '12 months', 'Half Yearly', '₹5,00,000.00', '₹1,500.50']) {
      assert.ok(html.includes(value), `Expected table value ${value}`)
    }
    for (const { productId, policyName } of products) {
      assert.ok(html.includes(`href="/policies/register?productId=${productId}"`))
      assert.ok(html.includes(`aria-label="Register for ${policyName}"`))
    }
    assert.doesNotMatch(html, /data-table--stacked/)
  } finally {
    await vite.close()
  }
})
