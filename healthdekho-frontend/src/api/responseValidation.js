export class InvalidResponseError extends Error {
  constructor(message = 'Unexpected API response.') {
    super(message)
    this.name = 'InvalidResponseError'
  }
}

export const isRecord = value => value !== null && typeof value === 'object' && !Array.isArray(value)
export const isText = value => typeof value === 'string' && Boolean(value.trim())
export const isUuid = value => typeof value === 'string'
  && /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i.test(value)
export const isPolicyNumber = value => typeof value === 'string' && /^HDP-[0-9]{4}-[0-9]{4,}$/.test(value)
export const isCount = value => Number.isSafeInteger(value) && value >= 0
export const isPositiveCount = value => isCount(value) && value > 0
export const isMoney = value => (typeof value === 'number' || typeof value === 'string')
  && /^\d+(?:\.\d{1,2})?$/.test(String(value))

export function isIsoDate(value) {
  if (typeof value !== 'string' || !/^\d{4}-\d{2}-\d{2}$/.test(value)) return false
  const date = new Date(`${value}T00:00:00Z`)
  return Number.isFinite(date.valueOf()) && date.toISOString().slice(0, 10) === value
}

export function isInstant(value) {
  return typeof value === 'string' && isIsoDate(value.slice(0, 10))
    && /T\d{2}:\d{2}:\d{2}(?:\.\d+)?(?:Z|[+-]\d{2}:\d{2})$/.test(value)
    && Number.isFinite(Date.parse(value))
}

export function requireResponse(data, validate, message) {
  if (!validate(data)) throw new InvalidResponseError(message)
  return data
}

export function validateList(data, validate, key, { complete = false, message } = {}) {
  if (!Array.isArray(data)) throw new InvalidResponseError(message)
  const keys = new Set()
  const items = data.filter(item => {
    if (!validate(item)) return false
    const id = item[key]
    if (keys.has(id)) return false
    keys.add(id)
    return true
  })
  const skipped = data.length - items.length
  if (skipped && (complete || !items.length)) throw new InvalidResponseError(message)
  return { items: skipped ? items : data, skipped }
}
