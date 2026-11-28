import { moneyResponseConfig } from '../api/moneyResponse.js'
import { isRequestTimeout } from '../api/requestFeedback.js'
import {
  isIsoDate, isMoney, isPolicyNumber, isPositiveCount, isRecord, isText, isUuid,
} from '../api/responseValidation.js'
import { validateInstallments } from '../payments/paymentResponses.js'

const kolkataCalendar = new Intl.DateTimeFormat('en-CA', {
  timeZone: 'Asia/Kolkata', year: 'numeric', month: '2-digit', day: '2-digit',
})

export function requestedProduct(search) {
  const selections = search.getAll('productId')
  if (selections.length === 1 && isUuid(selections[0])) {
    return { productId: selections[0].toLowerCase(), invalid: false }
  }
  return { productId: '', invalid: selections.length > 0 }
}

export function kolkataToday(now = new Date()) {
  const { year, month, day } = Object.fromEntries(
    kolkataCalendar.formatToParts(now).map(({ type, value }) => [type, value]),
  )
  return `${year}-${month}-${day}`
}

export function startDateIssue(startDate, today = kolkataToday()) {
  if (!startDate) return 'Choose a policy start date.'
  if (!isIsoDate(startDate)) return 'Enter a valid policy start date.'
  return startDate < today ? 'The start date cannot be in the past.' : ''
}

export async function readRegisteredSchedule(client, policyNumber, signal) {
  const { data } = await client.get(`/api/policies/by-number/${encodeURIComponent(policyNumber)}/installments`, { signal })
  return validateInstallments(data, false)
}

const unconfirmed = {
  status: 'uncertain',
  message: 'We could not confirm whether your policy was registered. Check My Policies on the Dashboard before trying again.',
}

export async function submitRegistration(client, { productId, startDate }, signal) {
  try {
    const { status, data } = await client.post('/api/policies', { productId, startDate }, { ...moneyResponseConfig, signal })
    if (status === 201 && isRecord(data) && isPolicyNumber(data.policyNumber) && isText(data.policyName)
        && isIsoDate(data.startDate) && data.startDate === startDate && isIsoDate(data.maturityDate)
        && isText(data.premiumFrequency) && isMoney(data.premiumAmount) && isMoney(data.totalPremiumPayable)
        && isPositiveCount(data.installmentCount) && (data.message == null || isText(data.message))) {
      return { status: 'success', data }
    }
    return unconfirmed
  } catch (error) {
    const { status, data } = error?.response ?? {}
    if (!status || isRequestTimeout(error) || [502, 503, 504].includes(status)) return unconfirmed

    const fallback = {
      403: 'You do not have access to register this policy.',
      404: 'The selected product or customer profile is unavailable.',
      409: 'The policy could not be registered because of a conflict. Review the available products.',
    }
    return {
      status: 'error',
      httpStatus: status,
      message: typeof data?.message === 'string' && data.message.trim()
        ? data.message
        : fallback[status] ?? 'Could not register this policy. Please try again.',
    }
  }
}
