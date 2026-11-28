import { readProfile } from '../api/insuranceReads.js'
import { useApiRead } from '../api/useApiRead.js'

export function useCustomerProfile() {
  return useApiRead(readProfile, undefined, 'Could not load your profile.')
}
