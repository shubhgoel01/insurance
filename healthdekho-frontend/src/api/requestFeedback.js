import { InvalidResponseError, isRecord, isText } from './responseValidation.js'

const defaultTimeout = 30_000

export function requestTimeout(value) {
  if (typeof value !== 'string' && typeof value !== 'number') return defaultTimeout
  const timeout = Number(value)
  return Number.isInteger(timeout) && timeout > 0 && timeout <= 2_147_483_647 ? timeout : defaultTimeout
}

export function isRequestTimeout(error) {
  return error?.code === 'ECONNABORTED' || error?.code === 'ETIMEDOUT' || error?.response?.status === 408
}

export function readFailureMessage(error, fallback) {
  if (isRequestTimeout(error)) return 'The request timed out. Try again.'
  if (error instanceof InvalidResponseError) return 'HealthDekho returned incomplete information. Try again.'
  return fallback
}

export function validationErrors(data) {
  return isRecord(data) ? Object.fromEntries(Object.entries(data).filter(([, value]) => isText(value))) : undefined
}

export async function resolveRead(load, signal, fallback) {
  if (signal.aborted) return null
  try {
    const data = await load()
    return signal.aborted ? null : { status: 'ready', data }
  } catch (error) {
    return signal.aborted ? null : {
      status: 'error', message: readFailureMessage(error, fallback), httpStatus: error?.response?.status,
      timedOut: isRequestTimeout(error),
    }
  }
}
