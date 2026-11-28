import { Link } from 'react-router'
import Icon from './Icon.jsx'

export default function RegisterPolicyLink({ productId, policyName }) {
  const query = new URLSearchParams({ productId })

  return (
    <Link
      className="register-policy-link data-table-action"
      to={`/policies/register?${query}`}
      aria-label={`Register for ${policyName}`}
    >
      Register <Icon name="arrow-right" />
    </Link>
  )
}
