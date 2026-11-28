import { useRef, useState } from 'react'
import { readProducts } from '../api/insuranceReads.js'
import { useApiRead } from '../api/useApiRead.js'
import Feedback from '../components/Feedback.jsx'
import FormField from '../components/FormField.jsx'
import Icon from '../components/Icon.jsx'
import PageHeader from '../components/PageHeader.jsx'
import SkippedRecordsNotice from '../components/SkippedRecordsNotice.jsx'
import { formatLabel } from '../utils/insuranceDisplay.js'
import { filterProducts, productFilterOptions } from './productFilters.js'
import ProductsTable from './ProductsTable.jsx'
import './ProductsPage.css'

const emptyFilters = { search: '', policyType: '', premiumFrequency: '' }
const countFormat = new Intl.NumberFormat('en-IN')

function FilterSelect({ id, label, blankLabel, options, value, onChange }) {
  return (
    <FormField id={id} label={label} as="select" value={value} onChange={onChange}>
      <option value="">{blankLabel}</option>
      {options.map(option => <option key={option} value={option}>{formatLabel(option)}</option>)}
    </FormField>
  )
}

function ProductResults({ products }) {
  const [filters, setFilters] = useState(emptyFilters)
  const searchField = useRef(null)
  const rows = filterProducts(products, filters)
  const hasFilters = Object.values(filters).some(Boolean)
  const filterSummary = hasFilters
    ? `Showing ${countFormat.format(rows.length)} of ${countFormat.format(products.length)} products`
    : `${countFormat.format(products.length)} ${products.length === 1 ? 'product' : 'products'} available`

  function updateFilter(field, value) {
    setFilters(current => ({ ...current, [field]: value }))
  }

  function clearFilters() {
    setFilters(emptyFilters)
    searchField.current?.focus()
  }

  return (
    <>
      <div className="products-filters" role="search" aria-label="Search and filter available products">
        <FormField
          id="product-search"
          label="Search products"
          type="search"
          placeholder="Policy name or product code"
          ref={searchField}
          value={filters.search}
          onChange={event => updateFilter('search', event.target.value)}
        />
        <FilterSelect id="product-type" label="Policy type" blankLabel="All policy types"
          options={productFilterOptions(products, 'policyType')} value={filters.policyType}
          onChange={event => updateFilter('policyType', event.target.value)} />
        <FilterSelect id="product-frequency" label="Premium frequency" blankLabel="All frequencies"
          options={productFilterOptions(products, 'premiumFrequency')} value={filters.premiumFrequency}
          onChange={event => updateFilter('premiumFrequency', event.target.value)} />
        <button className="secondary-button" type="button" onClick={clearFilters} disabled={!hasFilters}>
          Clear filters
        </button>
      </div>
      <div className="products-table-bar">
        <h2 id="products-table-heading">Insurance products</h2>
        <p role="status">{filterSummary}</p>
      </div>
      {rows.length ? <ProductsTable rows={rows} /> : (
        <div className="products-feedback">
          <Feedback>No products match your search and filters. Change or clear them to see more results.</Feedback>
        </div>
      )}
    </>
  )
}

export default function ProductsPage() {
  const products = useApiRead(readProducts, undefined, 'Could not load available products.')

  return (
    <div className="products-page">
      <div className="products-intro">
        <PageHeader
          id="products-heading"
          title="Available Products"
          description="Compare coverage, policy terms, and premiums before registering for a plan."
        />
        <span className="products-intro-icon"><Icon name="products" /></span>
      </div>

      <section className="products-catalog" aria-label="Available product catalog">
        {products.status === 'ready' && products.data.items.length > 0 ? (
          <>
            {products.data.skipped > 0 && (
              <div className="products-feedback"><SkippedRecordsNotice count={products.data.skipped} /></div>
            )}
            <ProductResults products={products.data.items} />
          </>
        ) : (
          <div className="products-feedback">
            {products.status === 'loading' && <Feedback>Loading available products…</Feedback>}
            {products.status === 'error' && (
              <>
                <Feedback tone="error">{products.message}</Feedback>
                <button className="secondary-button" type="button" onClick={products.retry}>Try again</button>
              </>
            )}
            {products.status === 'ready' && (
              <Feedback>No products are currently available to register.</Feedback>
            )}
          </div>
        )}
      </section>
    </div>
  )
}
