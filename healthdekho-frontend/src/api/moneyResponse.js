const moneyFields = new Set([
  'premiumAmount', 'sumInsured', 'totalPremiumPayable', 'totalPremiumPaid', 'totalRemainingPremiumAmount',
  'scheduledPremiumAmount', 'outstandingPremium', 'applicablePenalty', 'amountPaid', 'penaltyAmount',
  'totalAmountPaid', 'premiumApplied', 'cumulativePremiumPaid',
])

function readMoneyResponse(body) {
  if (typeof body !== 'string' || !body) return body

  try {
    // Preserve the backend's decimal digits before JavaScript rounds large JSON numbers.
    return JSON.parse(body, (field, value, context) =>
      moneyFields.has(field) && typeof value === 'number' ? context?.source ?? String(value) : value,
    )
  } catch {
    return body
  }
}

export const moneyResponseConfig = { transformResponse: [readMoneyResponse] }
