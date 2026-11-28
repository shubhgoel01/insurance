import { fromPaise, toPaise } from '../payments/paymentAmounts.js'
import { isIsoDate } from '../api/responseValidation.js'

const frequencyMonths = new Map([
  ['MONTHLY', 1],
  ['QUARTERLY', 3],
  ['HALF_YEARLY', 6],
  ['YEARLY', 12],
])

export function ageOnStartDate(dateOfBirth, startDate) {
  if (!isIsoDate(dateOfBirth) || !isIsoDate(startDate) || startDate < dateOfBirth) return null
  const years = Number(startDate.slice(0, 4)) - Number(dateOfBirth.slice(0, 4))
  return years - Number(startDate.slice(5) < dateOfBirth.slice(5))
}

export function catalogCommitment({ termMonths, premiumFrequency, premiumAmount }) {
  const monthsBetween = frequencyMonths.get(premiumFrequency)
  if (!monthsBetween || !Number.isSafeInteger(termMonths) || termMonths < 1 || termMonths % monthsBetween !== 0) {
    return { monthsBetween: null, installmentCount: null, indicativeTotal: null }
  }

  const installmentCount = termMonths / monthsBetween
  const premiumPaise = toPaise(premiumAmount)
  const indicativeTotal = premiumPaise != null && premiumPaise > 0n
    ? fromPaise(premiumPaise * BigInt(installmentCount))
    : null

  return { monthsBetween, installmentCount, indicativeTotal }
}
