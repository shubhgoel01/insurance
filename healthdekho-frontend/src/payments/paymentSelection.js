import { toPaise } from './paymentAmounts.js'

const policyNumberPattern = /^HDP-[0-9]{4}-[0-9]{4,}$/
const selectableStatuses = new Set(['PENDING', 'PARTIALLY_PAID', 'OVERDUE'])

export function validPolicyNumber(number) {
  return policyNumberPattern.test(number.trim())
}

export function canSelect(row) {
  return selectableStatuses.has(row.paymentStatus)
    && toPaise(row.outstandingPremium) > 0n
    && toPaise(row.applicablePenalty) !== null
}

export function selectedInstallments(installments, through) {
  return through == null ? [] : installments.filter(row => row.installmentNumber <= through && canSelect(row))
}

export function nextSelection(installments, through, number) {
  if (through == null || number > through) return number
  const preceding = selectedInstallments(installments, number - 1)
  return preceding.at(-1)?.installmentNumber ?? null
}

export function selectedTotal(installments) {
  return installments.reduce((total, row) =>
    total + toPaise(row.outstandingPremium) + toPaise(row.applicablePenalty), 0n)
}
