import { useEffect, useRef, useState } from 'react'
import { Link, useLocation, useNavigate } from 'react-router'
import { api } from '../api/client.js'
import { isRequestTimeout, validationErrors } from '../api/requestFeedback.js'
import { isText } from '../api/responseValidation.js'
import Feedback from '../components/Feedback.jsx'
import FormField from '../components/FormField.jsx'
import Icon from '../components/Icon.jsx'
import PageHeader from '../components/PageHeader.jsx'
import { requestAccountRegistration } from './authApi.js'
import { useAuth } from './context.js'
import { inspectRegistrationPassword, loginPasswordError } from './passwordRules.js'
import { registrationEmailError, registrationPhoneError } from './registrationRules.js'
import './AuthPage.css'

function PasswordFeedback({ feedback }) {
  const { requirements, percent, rating } = feedback
  return (
    <div className="password-feedback">
      <p className="password-feedback-heading" role="status">
        <strong>{rating}</strong> · {percent}% of requirements met
      </p>
      <meter min={0} max={100} value={percent} aria-label="Password requirements met" />
      <ul className="password-requirements" role="list" aria-label="Password requirements">
        {requirements.map(({ label, met }) => (
          <li key={label} className={met ? 'password-requirement-met' : undefined}>
            <Icon name={met ? 'check-circle' : 'circle'} />
            <span>{label}<span className="sr-only">, {met ? 'met' : 'not met'}</span></span>
          </li>
        ))}
      </ul>
    </div>
  )
}

export default function AuthPage({ isRegistration = false }) {
  const { signIn } = useAuth()
  const navigate = useNavigate()
  const location = useLocation()
  const [submitting, setSubmitting] = useState(false)
  const [uncertain, setUncertain] = useState(false)
  const [error, setError] = useState('')
  const [fieldErrors, setFieldErrors] = useState({})
  const [registrationPassword, setRegistrationPassword] = useState('')
  const [showPassword, setShowPassword] = useState(false)
  const pending = useRef(null)
  useEffect(() => () => pending.current?.abort(), [])
  const passwordFeedback = inspectRegistrationPassword(registrationPassword)
  const heading = isRegistration ? 'Create an account' : 'Sign in'
  const today = new Date()
  const maxBirthDate = [
    today.getFullYear(),
    String(today.getMonth() + 1).padStart(2, '0'),
    String(today.getDate()).padStart(2, '0'),
  ].join('-')

  function setFieldError(field, message) {
    setFieldErrors(previous => previous[field] === message ? previous : { ...previous, [field]: message })
  }

  async function handleSubmit(event) {
    event.preventDefault()
    if (pending.current || uncertain) return

    const fields = new FormData(event.currentTarget)
    const email = fields.get('email').trim()
    const password = fields.get('password')
    const fullName = isRegistration ? fields.get('fullName').trim() : ''
    const phone = isRegistration ? fields.get('phone').trim() : ''
    const clientErrors = {}

    if (isRegistration) {
      if (!fullName) clientErrors.fullName = 'Full name is required.'
      const emailError = registrationEmailError(email)
      if (emailError) clientErrors.email = emailError
      const phoneError = registrationPhoneError(phone)
      if (phoneError) clientErrors.phone = phoneError
      if (!inspectRegistrationPassword(password).valid) clientErrors.password = 'Meet all five password requirements.'
    } else {
      const passwordError = loginPasswordError(password)
      if (passwordError) clientErrors.password = passwordError
    }

    setError('')
    setFieldErrors(clientErrors)
    if (Object.keys(clientErrors).length) return

    const controller = new AbortController()
    pending.current = controller
    const { signal } = controller
    setSubmitting(true)
    try {
      if (isRegistration) {
        const outcome = await requestAccountRegistration(api, {
          fullName,
          email,
          password,
          dateOfBirth: fields.get('dateOfBirth'),
          phone,
        }, signal)
        if (signal.aborted) return
        if (outcome.status === 'uncertain') {
          setUncertain(true)
          return
        }
        navigate('/login', { replace: true, state: { registered: true } })
      } else {
        await signIn({ email, password }, signal)
        if (!signal.aborted) navigate('/dashboard', { replace: true })
      }
    } catch (failure) {
      if (signal.aborted) return
      const { status, data } = failure.response ?? {}
      if (status === 400) {
        setFieldErrors(validationErrors(data?.errors) ?? {})
      }
      if (status === 400 || status === 409) {
        setError(isText(data?.detail) ? data.detail : 'Check your details and try again.')
      } else if (!isRegistration && status === 401) {
        setError('Invalid email or password.')
      } else if (isRequestTimeout(failure)) {
        setError('The sign-in request timed out. Try again.')
      } else if (!failure.response && failure.request) {
        setError('Could not reach HealthDekho. Please try again.')
      } else {
        setError(isRegistration ? 'Could not create your account.' : 'Could not sign in. Please try again.')
      }
    } finally {
      pending.current = null
      if (!signal.aborted) setSubmitting(false)
    }
  }

  return (
    <div className="auth-card">
      <PageHeader
        id="auth-title"
        title={heading}
        description={isRegistration
          ? 'Enter your details to get started with HealthDekho.'
          : 'Use your email and password to access your HealthDekho account.'}
      />
      {!isRegistration && location.state?.registered && (
        <Feedback tone="success">Account created. Sign in to continue.</Feedback>
      )}
      {error && <Feedback tone="error">{error}</Feedback>}
      {uncertain && (
        <Feedback tone="warning">
          We couldn’t confirm whether your account was created. Try signing in with the email and password you entered before registering again.
        </Feedback>
      )}
      <form onSubmit={handleSubmit} aria-busy={submitting}>
        <fieldset disabled={submitting || uncertain}>
          {isRegistration && (
            <FormField
              id="fullName" label="Full name" autoComplete="name" required
              error={fieldErrors.fullName}
              onInvalid={() => setFieldError('fullName', 'Full name is required.')}
              onChange={() => setFieldError('fullName', '')}
            />
          )}
          <FormField
            id="email"
            label="Email"
            type={isRegistration ? 'text' : 'email'}
            inputMode="email"
            autoComplete="email"
            placeholder="you@example.com"
            required
            error={fieldErrors.email}
            onInvalid={event => setFieldError('email', event.target.validity.valueMissing
              ? 'Email is required.' : 'Enter a valid email address.')}
            onChange={() => setFieldError('email', '')}
            onBlur={isRegistration ? event => setFieldError('email', registrationEmailError(event.target.value.trim())) : undefined}
          />
          {isRegistration && (
            <div className="auth-field-row">
              <FormField
                id="dateOfBirth"
                label="Date of birth"
                type="date"
                autoComplete="bday"
                max={maxBirthDate}
                required
                error={fieldErrors.dateOfBirth}
                onInvalid={event => setFieldError('dateOfBirth', event.target.validity.rangeOverflow
                  ? 'Date of birth cannot be in the future.' : 'Enter a valid date of birth.')}
                onChange={() => setFieldError('dateOfBirth', '')}
              />
              <FormField
                id="phone"
                label="Phone number"
                type="tel"
                autoComplete="tel"
                required
                error={fieldErrors.phone}
                onInvalid={() => setFieldError('phone', 'Phone number is required.')}
                onChange={() => setFieldError('phone', '')}
                onBlur={event => setFieldError('phone', registrationPhoneError(event.target.value.trim()))}
              />
            </div>
          )}
          <FormField
            id="password"
            label="Password"
            type={showPassword ? 'text' : 'password'}
            autoComplete={isRegistration ? 'new-password' : 'current-password'}
            required
            error={fieldErrors.password}
            onInvalid={() => setFieldError('password', 'Password is required.')}
            onChange={event => {
              if (isRegistration) setRegistrationPassword(event.target.value)
              setFieldError('password', '')
            }}
            hint={isRegistration ? <PasswordFeedback feedback={passwordFeedback} /> : undefined}
            action={(
              <button
                className="password-toggle"
                type="button"
                aria-label={showPassword ? 'Hide password' : 'Show password'}
                aria-controls="password"
                onClick={() => setShowPassword(previous => !previous)}
              >
                <Icon name={showPassword ? 'eye-off' : 'eye'} />
              </button>
            )}
          />
          <button className="primary-button auth-primary" type="submit" disabled={isRegistration && !passwordFeedback.valid}>
            {submitting ? (isRegistration ? 'Creating account…' : 'Signing in…') : heading}
          </button>
        </fieldset>
      </form>
      <p className="auth-switch">
        {isRegistration ? 'Already have an account? ' : 'New to HealthDekho? '}
        <Link to={isRegistration ? '/login' : '/register'}>{isRegistration ? 'Sign in' : 'Create an account'}</Link>
      </p>
    </div>
  )
}
