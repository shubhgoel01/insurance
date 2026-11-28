const utf8Length = password => new TextEncoder().encode(password).length

export function loginPasswordError(password) {
  // Hibernate Validator's @NotBlank uses Java String.trim().
  const isBlank = Array.from(password).every(character => character.charCodeAt(0) <= 32)
  if (isBlank) return 'Password is required.'
  return utf8Length(password) > 72 ? 'Password must be at most 72 UTF-8 bytes.' : ''
}

export function inspectRegistrationPassword(password) {
  // The backend regex also counts Unicode code points, including supplementary characters.
  const length = Array.from(password).length
  const requirements = [
    { label: '8 to 16 characters', met: length >= 8 && length <= 16 },
    { label: 'An uppercase letter', met: /\p{Lu}/u.test(password) },
    { label: 'A lowercase letter', met: /\p{Ll}/u.test(password) },
    { label: 'A digit', met: /\p{Nd}/u.test(password) },
    { label: 'A special character', met: /[\p{P}\p{S}]/u.test(password) },
  ]
  const percent = requirements.filter(requirement => requirement.met).length * 20
  const rating = { 0: 'Weak', 20: 'Weak', 40: 'Weak', 60: 'Fair', 80: 'Good', 100: 'Strong' }[percent]
  return { requirements, percent, rating, valid: percent === 100 && utf8Length(password) <= 72 }
}
