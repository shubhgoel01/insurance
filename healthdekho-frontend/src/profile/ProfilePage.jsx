import { useRef } from 'react'
import { useAuth } from '../auth/context.js'
import DetailList from '../components/DetailList.jsx'
import Feedback from '../components/Feedback.jsx'
import Icon from '../components/Icon.jsx'
import PageHeader from '../components/PageHeader.jsx'
import { formatDate } from '../utils/insuranceDisplay.js'
import { useCustomerProfile } from './useCustomerProfile.js'
import './ProfilePage.css'

function ProfileOverview({ fullName }) {
  const words = fullName.trim().split(/\s+/)
  const avatarNames = words.length === 1 ? words : [words[0], words.at(-1)]
  const initials = avatarNames.map(word => [...word][0]).join('').toUpperCase()

  return (
    <section className="customer-profile-overview" aria-labelledby="customer-profile-name">
      <span className="customer-profile-avatar" aria-hidden="true">{initials || <Icon name="user" />}</span>
      <h2 id="customer-profile-name">{fullName}</h2>
      <span className="customer-profile-access">Read-only profile</span>
    </section>
  )
}

function PersonalDetails({ info }) {
  return (
    <div className="customer-profile-groups">
      <section aria-labelledby="customer-profile-identity">
        <h3 id="customer-profile-identity">Identity</h3>
        <DetailList fields={[
          ['Full name', info.fullName],
          ['Date of birth', <time dateTime={info.dateOfBirth}>{formatDate(info.dateOfBirth)}</time>],
        ]} />
      </section>
      <section aria-labelledby="customer-profile-contact">
        <h3 id="customer-profile-contact">Contact details</h3>
        <DetailList fields={[
          ['Email address', info.email],
          ['Phone number', info.phone?.trim() || <span className="customer-profile-missing">No phone number on file</span>],
        ]} />
      </section>
    </div>
  )
}

function AccountSecurity({ onSignOut }) {
  return (
    <section className="customer-profile-card" aria-labelledby="customer-profile-account">
      <header className="customer-profile-card-heading">
        <span className="customer-profile-icon"><Icon name="log-out" /></span>
        <h2 id="customer-profile-account">Account &amp; security</h2>
      </header>
      <DetailList fields={[['Sign-in method', 'Email and password']]} />
      <div className="customer-profile-session">
        <p>Signing out ends your HealthDekho session in this browser tab.</p>
        <button type="button" className="secondary-button" onClick={onSignOut}>
          <Icon name="log-out" /> Sign out
        </button>
      </div>
    </section>
  )
}

export default function ProfilePage() {
  const profile = useCustomerProfile()
  const { signOut } = useAuth()
  const detailsHeading = useRef(null)
  const info = profile.status === 'ready' ? profile.data : null

  function retryProfile() {
    detailsHeading.current?.focus()
    profile.retry()
  }

  return (
    <div className="customer-profile-page">
      <PageHeader title="Profile" description="View your personal and contact details and manage your current session." />
      {info && <ProfileOverview fullName={info.fullName} />}
      <div className="customer-profile-grid">
        <section className="customer-profile-card" aria-labelledby="customer-profile-personal">
          <header className="customer-profile-card-heading">
            <span className="customer-profile-icon"><Icon name="user" /></span>
            <h2 id="customer-profile-personal" tabIndex={-1} ref={detailsHeading}>Personal information</h2>
          </header>
          {profile.status === 'loading' ? (
            <Feedback>Loading your profile…</Feedback>
          ) : info ? (
            <PersonalDetails info={info} />
          ) : (
            <div className="customer-profile-retry">
              <Feedback tone="error">{profile.message}</Feedback>
              <button type="button" className="secondary-button" onClick={retryProfile}>Try again</button>
            </div>
          )}
        </section>
        <AccountSecurity onSignOut={signOut} />
      </div>
    </div>
  )
}
