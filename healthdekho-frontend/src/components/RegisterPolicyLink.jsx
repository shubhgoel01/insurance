import { Link } from 'react-router'

export default function RegisterPolicyLink({ productId, policyName }) {
  const query = new URLSearchParams({ productId })

  return (
    <Link
      className="register-policy-link"
      to={`/policies/register?${query}`}
      aria-label={`Register for ${policyName}`}
    >
      Register
    </Link>
  )
}
