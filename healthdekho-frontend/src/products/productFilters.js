import { formatLabel } from '../utils/insuranceDisplay.js'

export function productFilterOptions(products, field) {
  return [...new Set(products.map(product => product[field]))]
    .sort((left, right) => formatLabel(left).localeCompare(formatLabel(right), 'en-IN'))
}

export function filterProducts(products, { search, policyType, premiumFrequency }) {
  const query = search.trim().toLocaleLowerCase('en-IN')

  return products.filter(product => {
    const searchable = `${product.productCode} ${product.policyName}`.toLocaleLowerCase('en-IN')
    return searchable.includes(query)
      && (!policyType || product.policyType === policyType)
      && (!premiumFrequency || product.premiumFrequency === premiumFrequency)
  })
}
