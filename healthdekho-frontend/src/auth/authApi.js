import { isCustomerProfile } from '../api/insuranceReads.js'
import { isRequestTimeout } from '../api/requestFeedback.js'
import { isText, isUuid } from '../api/responseValidation.js'

export async function requestAccountRegistration(client, details, signal) {
  try {
    const { status, data } = await client.post('/api/auth/register', details, { skipAuth: true, signal })
    if (status === 201 && isCustomerProfile(data) && isUuid(data.customerId)
        && isText(data.phone) && isText(data.customerStatus)) {
      return { status: 'success' }
    }
  } catch (error) {
    const status = error?.response?.status
    if (status && status < 500 && !isRequestTimeout(error)) throw error
  }
  return { status: 'uncertain' }
}
