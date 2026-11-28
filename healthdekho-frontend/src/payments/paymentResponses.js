import {
  isInstant, isIsoDate, isMoney, isPolicyNumber, isPositiveCount, isRecord, isText, requireResponse, validateList,
} from '../api/responseValidation.js'
import { paymentMethods } from './paymentAmounts.js'

const policyStatuses = new Set(['FULLY_PAID', 'OVERDUE', 'PARTIALLY_PAID', 'UNPAID'])
const installmentStatuses = new Set(['PENDING', 'PARTIALLY_PAID', 'OVERDUE', 'PAID'])
const isMethod = value => typeof value === 'string' && Object.hasOwn(paymentMethods, value)

export function isPolicyPaymentStatus(status) {
  return policyStatuses.has(status)
}

export function isPolicyPaymentDetails(data) {
  return isRecord(data) && isPolicyNumber(data.policyNumber) && isText(data.customerName) && isText(data.policyName)
    && isPositiveCount(data.termMonths) && isIsoDate(data.startDate) && isIsoDate(data.maturityDate)
    && isMoney(data.totalPremiumPayable) && isMoney(data.totalPremiumPaid) && isMoney(data.totalRemainingPremiumAmount)
    && isPolicyPaymentStatus(data.policyPaymentStatus)
}

export function validateInstallments(data, complete = true) {
  return validateList(data, row => isRecord(row) && isPositiveCount(row.installmentNumber)
    && isIsoDate(row.dueDate) && isIsoDate(row.gracePeriodEndDate) && isMoney(row.scheduledPremiumAmount)
    && isMoney(row.outstandingPremium) && isMoney(row.applicablePenalty) && installmentStatuses.has(row.paymentStatus),
  'installmentNumber', { complete })
}

export function validatePaymentHistory(data, customerWide = false) {
  return validateList(data, row => isRecord(row) && (!customerWide || isPolicyNumber(row.policyNumber))
    && isText(row.transactionReference) && isIsoDate(row.paymentDate) && isMethod(row.paymentMethod)
    && isMoney(row.amountPaid) && isMoney(row.penaltyAmount), 'transactionReference')
}

export function validatePaymentReceipt(receipt, policyNumber, installmentNumbers, method) {
  requireResponse(receipt, data => isRecord(data) && data.policyNumber === policyNumber
    && data.paymentMethod === method && isMethod(data.paymentMethod) && isIsoDate(data.paymentDate)
    && isInstant(data.createdAt) && isMoney(data.totalAmountPaid) && isPolicyPaymentStatus(data.policyPaymentStatus)
    && Array.isArray(data.allocations) && data.allocations.length > 0)

  const remaining = new Set(installmentNumbers)
  validateList(receipt.allocations, row => isRecord(row) && isText(row.transactionReference)
    && isPositiveCount(row.installmentNumber) && remaining.delete(row.installmentNumber)
    && isMoney(row.amountPaid) && isMoney(row.premiumApplied) && isMoney(row.penaltyAmount)
    && isMoney(row.cumulativePremiumPaid) && isMoney(row.outstandingPremium) && installmentStatuses.has(row.paymentStatus),
  'transactionReference', { complete: true })
  return receipt
}
