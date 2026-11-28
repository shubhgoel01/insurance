import { isProduct } from '../api/insuranceReads.js'
import { isRequestTimeout, validationErrors } from '../api/requestFeedback.js'
import {
  InvalidResponseError, isCount, isInstant, isPositiveCount, isRecord, isText, isUuid, requireResponse, validateList,
} from '../api/responseValidation.js'

const endpoint = '/api/recommendations'
const unexpected = 'Unexpected recommendation response.'
const optionalText = value => value == null || typeof value === 'string'

function recommendationResult(data) {
  requireResponse(data, row => isRecord(row) && isUuid(row.requestId) && isCount(row.calculatedAge), unexpected)
  const { items, skipped } = validateList(data.recommendations, row => isProduct(row)
    && isText(row.recommendationReason) && isText(row.suitability) && isPositiveCount(row.rankOrder),
  'productId', { message: unexpected })
  return skipped ? { ...data, recommendations: items, skipped } : data
}

export async function readRecommendations(client, requestId, signal) {
  const { data } = await client.get(requestId ? `${endpoint}/${encodeURIComponent(requestId)}` : endpoint, { signal })
  if (!requestId) {
    return validateList(data, row => isRecord(row) && isUuid(row.requestId)
      && isCount(row.calculatedAge) && isInstant(row.requestedAt), 'requestId', { message: unexpected })
  }

  requireResponse(data, row => isRecord(row) && row.requestId === requestId && isInstant(row.requestedAt)
    && optionalText(row.insuranceGoals) && optionalText(row.preferredInsuranceType)
    && (row.preferredTermMonths == null || isPositiveCount(row.preferredTermMonths))
    && optionalText(row.modelName) && optionalText(row.modelVersion) && optionalText(row.promptVersion), unexpected)
  return recommendationResult(data)
}

export async function requestRecommendations(client, inputs, signal) {
  const { status, data } = await client.post(endpoint, inputs, { signal })
  if (status !== 201) throw new InvalidResponseError(unexpected)
  return recommendationResult(data)
}

export function recommendationGenerationError(error) {
  const { status, data } = error?.response ?? {}
  if (isRequestTimeout(error) || error instanceof InvalidResponseError) {
    return {
      status: 'error',
      message: isRequestTimeout(error)
        ? 'The recommendation request timed out. Check your recommendation history before trying again.'
        : 'We couldn’t display the response. Check your recommendation history before trying again.',
    }
  }
  if (status === 400) {
    return {
      status: 'error',
      message: isText(data?.detail) ? data.detail : 'Check your recommendation inputs and try again.',
      errors: validationErrors(data?.errors),
    }
  }
  if (!error?.response && error?.request) {
    return { status: 'error', message: 'Could not reach HealthDekho. Check your connection and try again.' }
  }

  const message = {
    502: 'The recommendation provider could not complete the request. Please try again.',
    503: 'The recommendation service is currently unavailable. Please try again later.',
  }[status] || 'Could not generate recommendations. Please try again.'
  return { status: 'error', message }
}
