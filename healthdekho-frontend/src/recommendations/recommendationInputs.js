export function recommendationInputs(fields) {
  const dateOfBirth = fields.get('dateOfBirth')
  const insuranceGoals = fields.get('insuranceGoals').trim()
  const preferredTerm = fields.get('preferredTermMonths')
  const preferredInsuranceType = fields.get('preferredInsuranceType').trim()

  return {
    ...(dateOfBirth && { dateOfBirth }),
    ...(insuranceGoals && { insuranceGoals }),
    ...(preferredTerm && { preferredTermMonths: Number(preferredTerm) }),
    ...(preferredInsuranceType && { preferredInsuranceType }),
  }
}
