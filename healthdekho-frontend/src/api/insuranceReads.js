import {
  isIsoDate, isMoney, isPolicyNumber, isPositiveCount, isRecord, isText, isUuid, requireResponse, validateList,
} from './responseValidation.js'

function hasProductTerms(data) {
  return isText(data.policyName) && isPositiveCount(data.termMonths)
    && isText(data.premiumFrequency) && isMoney(data.premiumAmount)
}

export function isCustomerProfile(data) {
  return isRecord(data) && isText(data.fullName) && isIsoDate(data.dateOfBirth)
    && isText(data.email) && (data.phone == null || typeof data.phone === 'string')
}

export function isProduct(data) {
  return isRecord(data) && hasProductTerms(data) && isUuid(data.productId) && isText(data.productCode)
    && isText(data.policyType) && isMoney(data.sumInsured)
}

export function isPolicy(data) {
  return isRecord(data) && hasProductTerms(data) && isPolicyNumber(data.policyNumber)
    && isText(data.policyType) && isIsoDate(data.startDate) && isIsoDate(data.maturityDate)
    && isMoney(data.sumInsured) && isText(data.policyStatus)
}

export async function readProfile(client, _, signal) {
  const { data } = await client.get('/api/customers/me', { signal })
  return requireResponse(data, isCustomerProfile)
}

export async function readProducts(client, _, signal) {
  const { data } = await client.get('/api/products/available', { signal })
  return validateList(data, isProduct, 'productId')
}

export async function readPolicies(client, _, signal) {
  const { data } = await client.get('/api/policies', { signal })
  return validateList(data, isPolicy, 'policyNumber')
}
