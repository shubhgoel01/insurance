import { isRequestTimeout, readFailureMessage } from '../api/requestFeedback.js'
import { isText, requireResponse } from '../api/responseValidation.js'
import { paymentBody, paymentResponseConfig } from './paymentAmounts.js'
import { isPolicyPaymentStatus, validatePaymentReceipt } from './paymentResponses.js'

function paymentErrorMessage(error, fallback) {
  const { status, data } = error?.response ?? {}
  if (status === 404) return 'Policy not found. Check the number or choose one of your policies.'
  if (isText(data?.detail)) return data.detail
  if (status === 503) return 'The policy payment service is temporarily unavailable. Try again later.'
  return fallback
}

export async function readPayment(client, path, signal, parse, fallback) {
  try {
    const { data } = await client.get(path, { ...paymentResponseConfig, signal })
    return { status: 'ready', data: parse(data) }
  } catch (error) {
    return { status: 'error', message: readFailureMessage(error, paymentErrorMessage(error, fallback)) }
  }
}

export async function readPolicyPaymentStatus(client, policyNumber, signal) {
  const { data } = await client.get(`/api/policies/by-number/${encodeURIComponent(policyNumber)}`, { signal })
  return requireResponse(data, response => response?.policyNumber === policyNumber
    && isPolicyPaymentStatus(response.policyPaymentStatus)).policyPaymentStatus
}

export async function submitPayment(client, policyNumber, installmentNumbers, paise, paymentMethod, signal) {
  try {
    const { status, data } = await client.post(
      `/api/policies/by-number/${encodeURIComponent(policyNumber)}/payments`,
      paymentBody(installmentNumbers, paise, paymentMethod),
      {
        ...paymentResponseConfig,
        headers: { 'Content-Type': 'application/json' },
        signal,
      },
    )
    if (status === 201) {
      return { status: 'success', receipt: validatePaymentReceipt(data, policyNumber, installmentNumbers, paymentMethod) }
    }
  } catch (error) {
    const { status, data } = error?.response ?? {}
    // A missing response or gateway failure can occur after the server has committed a payment.
    if (status && !isRequestTimeout(error) && ![502, 504].includes(status) && (status < 500 || isText(data?.detail))) {
      return {
        status: 'error',
        httpStatus: status,
        message: paymentErrorMessage(error, 'Could not submit payment. Try again.'),
      }
    }
  }
  return { status: 'uncertain' }
}
