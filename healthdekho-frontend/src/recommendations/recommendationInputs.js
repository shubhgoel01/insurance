export const maxPreferredTermMonths = 2147483647

export function recommendationInputs(fields) {
  const dateOfBirth = fields.get('dateOfBirth')
  const insuranceGoals = (fields.get('insuranceGoals') ?? '').trim()
  const preferredTerm = fields.get('preferredTermMonths')
  const preferredInsuranceType = (fields.get('preferredInsuranceType') ?? '').trim()

  return {
    ...(dateOfBirth && { dateOfBirth }),
    ...(insuranceGoals && { insuranceGoals }),
    ...(preferredTerm && { preferredTermMonths: Number(preferredTerm) }),
    ...(preferredInsuranceType && { preferredInsuranceType }),
  }
}

export function validateRecommendationInputs(inputs) {
  if (!Object.keys(inputs).length) {
    return { message: 'Enter at least one field to get recommendations.' }
  }

  const errors = {}
  const { insuranceGoals, preferredInsuranceType, preferredTermMonths } = inputs
  if (insuranceGoals?.includes('\0')) {
    errors.insuranceGoals = 'Insurance goals must not contain NUL characters.'
  }
  if (preferredInsuranceType?.includes('\0')) {
    errors.preferredInsuranceType = 'Preferred insurance type must not contain NUL characters.'
  }
  if (preferredTermMonths !== undefined &&
      (!Number.isInteger(preferredTermMonths) || preferredTermMonths < 1 || preferredTermMonths > maxPreferredTermMonths)) {
    errors.preferredTermMonths = 'Enter a positive whole number of months within the supported range.'
  }

  return Object.keys(errors).length ? { message: 'Check your recommendation inputs and try again.', errors } : null
}
