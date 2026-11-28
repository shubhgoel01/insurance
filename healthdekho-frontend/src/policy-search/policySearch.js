import { isIsoDate, isPolicyNumber, requireResponse } from '../api/responseValidation.js'
import { readPayment } from '../payments/paymentApi.js'
import { isPolicyPaymentDetails } from '../payments/paymentResponses.js'
import { kolkataToday } from '../registration/registrationApi.js'

export const emptyCriteria = { customerName: '', policyNumber: '', dateOfBirth: '' }
export const policySearchPageSize = 8

export function policySearchCriteria(values) {
  return {
    customerName: values.customerName.trim(),
    policyNumber: values.policyNumber.trim().toUpperCase(),
    dateOfBirth: values.dateOfBirth,
  }
}

export function validatePolicySearch({ customerName, policyNumber, dateOfBirth }, today = kolkataToday()) {
  if (!customerName && !policyNumber && !dateOfBirth) return { form: 'Enter a customer name or a policy number.' }
  if (policyNumber && !isPolicyNumber(policyNumber)) return { policyNumber: 'Enter a valid policy number, such as HDP-2026-0001.' }
  if (dateOfBirth && !isIsoDate(dateOfBirth)) return { dateOfBirth: 'Enter a valid date of birth.' }
  if (dateOfBirth && dateOfBirth > today) return { dateOfBirth: 'Date of birth must be today or earlier.' }
  if (dateOfBirth && !policyNumber) return { policyNumber: 'Enter a policy number to search with a date of birth.' }
  if (customerName && policyNumber) return { form: 'Search by name alone, or use a policy number with an optional date of birth.' }
  return {}
}

export function matchingPolicies(policies, customer, criteria) {
  if (criteria.customerName && !customer.fullName.toLowerCase().includes(criteria.customerName.toLowerCase())) return []
  if (criteria.dateOfBirth && criteria.dateOfBirth !== customer.dateOfBirth) return []
  return criteria.policyNumber ? policies.filter(policy => policy.policyNumber === criteria.policyNumber) : policies
}

export async function readSearchDetails(client, pageKey, signal) {
  const entries = await Promise.all(pageKey.split('|').map(async policyNumber => {
    const path = `/api/policies/by-number/${encodeURIComponent(policyNumber)}`
    const result = await readPayment(client, path, signal, data => requireResponse(data,
      row => isPolicyPaymentDetails(row) && row.policyNumber === policyNumber), 'Could not load payment details.')
    return [policyNumber, result]
  }))
  return Object.fromEntries(entries)
}
