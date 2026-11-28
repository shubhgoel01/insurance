import { formatDate } from '../utils/insuranceDisplay.js'
import { useCustomerProfile } from './useCustomerProfile.js'

export default function ProfilePage() {
  const profile = useCustomerProfile()
  const info = profile.data

  return (
    <section className="page-card" aria-labelledby="profile-title">
      <h1 id="profile-title">Profile</h1>
      {profile.status === 'loading' && <p role="status">Loading your profile…</p>}
      {profile.status === 'error' && (
        <>
          <p role="alert">Could not load your profile.</p>
          <button type="button" className="secondary-button" onClick={profile.retry}>Try again</button>
        </>
      )}
      {info && (
        <dl className="profile-details">
          <div><dt>Full name</dt><dd>{info.fullName}</dd></div>
          <div><dt>Date of birth</dt><dd>{formatDate(info.dateOfBirth)}</dd></div>
          <div><dt>Email</dt><dd>{info.email}</dd></div>
          <div><dt>Phone</dt><dd>{info.phone || 'Unavailable'}</dd></div>
        </dl>
      )}
    </section>
  )
}
