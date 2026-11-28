import { useState } from 'react'
import { Link, useLocation, useNavigate } from 'react-router'
import { registerCustomer } from '../api/client.js'
import { useAuth } from './context.js'
import { inspectRegistrationPassword, loginPasswordError } from './passwordRules.js'
import { registrationEmailError, registrationPhoneError } from './registrationRules.js'

function Field({ label, error, id, hint, ...inputProps }) {
  const description = [error && `${id}-error`, hint && `${id}-hint`].filter(Boolean).join(' ')
  return (
    <div className="form-field">
      <label htmlFor={id}>{label}</label>
      <input
        id={id}
        name={id}
        aria-invalid={error ? true : undefined}
        aria-describedby={description || undefined}
        {...inputProps}
      />
      {error && <p className="field-error" id={`${id}-error`}>{error}</p>}
      {hint && <div className="password-feedback" id={`${id}-hint`}>{hint}</div>}
    </div>
  )
}

function PasswordFeedback({ feedback }) {
  const { requirements, percent, rating } = feedback
  return (
    <>
      <p role="status">{rating} · {percent}% of requirements met</p>
      <meter min={0} max={100} value={percent} aria-label="Password requirements met" />
      <ul className="password-requirements">
        {requirements.map(({ label, met }) => (
          <li key={label} className={met ? 'password-requirement-met' : undefined}>
            {label} <span>{met ? 'Met' : 'Not met'}</span>
          </li>
        ))}
      </ul>
      <p>This measures requirement completion only and does not guarantee password security.</p>
    </>
  )
}

export default function AuthPage({ isRegistration = false }) {
  const { signIn } = useAuth()
  const navigate = useNavigate()
  const location = useLocation()
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState('')
  const [fieldErrors, setFieldErrors] = useState({})
  const [registrationPassword, setRegistrationPassword] = useState('')
  const passwordFeedback = inspectRegistrationPassword(registrationPassword)
  const heading = isRegistration ? 'Create an account' : 'Sign in'
  const today = new Date()
  const maxBirthDate = [
    today.getFullYear(),
    String(today.getMonth() + 1).padStart(2, '0'),
    String(today.getDate()).padStart(2, '0'),
  ].join('-')

  function setFieldError(field, message) {
    setFieldErrors(previous => ({ ...previous, [field]: message }))
  }

  async function handleSubmit(event) {
    event.preventDefault()
    if (submitting) return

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

    setSubmitting(true)
    try {
      if (isRegistration) {
        await registerCustomer({
          fullName,
          email,
          password,
          dateOfBirth: fields.get('dateOfBirth'),
          phone,
        })
        navigate('/login', { replace: true, state: { registered: true } })
      } else {
        await signIn({ email, password })
        navigate('/dashboard', { replace: true })
      }
    } catch (failure) {
      const { status, data } = failure.response ?? {}
      if (status === 400 && data?.errors) {
        setFieldErrors(data.errors)
      }
      if (status === 400 || status === 409) {
        setError(data?.detail || 'Check your details and try again.')
      } else if (!isRegistration && status === 401) {
        setError('Invalid email or password.')
      } else if (!failure.response && failure.request) {
        setError('Could not reach HealthDekho. Please try again.')
      } else {
        setError(isRegistration ? 'Could not create your account.' : 'Could not sign in. Please try again.')
      }
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <main className="auth-page">
      <div className="auth-panel">
        <div className="brand">
          <span className="brand-mark" aria-hidden="true" />
          HealthDekho
        </div>
        <p className="portal-label">Customer portal</p>
      </div>
      <section className="auth-content" aria-labelledby="auth-title">
        <div className="auth-card">
          <h1 id="auth-title">{heading}</h1>
          {!isRegistration && location.state?.registered && (
            <p className="notice notice-success" role="status">Account created. Sign in to continue.</p>
          )}
          {error && <p className="notice notice-error" role="alert">{error}</p>}
          <form onSubmit={handleSubmit} aria-busy={submitting}>
            <fieldset disabled={submitting}>
              {isRegistration && (
                <Field id="fullName" label="Full name" autoComplete="name" required error={fieldErrors.fullName} />
              )}
              <Field
                id="email"
                label="Email"
                type={isRegistration ? 'text' : 'email'}
                inputMode="email"
                autoComplete="email"
                required
                error={fieldErrors.email}
                onInvalid={isRegistration ? () => setFieldError('email', 'Email is required.') : undefined}
                onChange={isRegistration ? () => setFieldError('email', '') : undefined}
                onBlur={isRegistration ? event => setFieldError('email', registrationEmailError(event.target.value.trim())) : undefined}
              />
              <Field
                id="password"
                label="Password"
                type="password"
                autoComplete={isRegistration ? 'new-password' : 'current-password'}
                required
                error={fieldErrors.password}
                onChange={isRegistration ? event => {
                  setRegistrationPassword(event.target.value)
                  setFieldError('password', '')
                } : undefined}
                hint={isRegistration ? <PasswordFeedback feedback={passwordFeedback} /> : undefined}
              />
              {isRegistration && (
                <>
                  <Field
                    id="dateOfBirth"
                    label="Date of birth"
                    type="date"
                    autoComplete="bday"
                    max={maxBirthDate}
                    required
                    error={fieldErrors.dateOfBirth}
                  />
                  <Field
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
                </>
              )}
              <button className="primary-button" type="submit" disabled={isRegistration && !passwordFeedback.valid}>
                {submitting ? (isRegistration ? 'Creating account…' : 'Signing in…') : heading}
              </button>
            </fieldset>
          </form>
          <p className="auth-switch">
            {isRegistration ? 'Already have an account? ' : 'New to HealthDekho? '}
            <Link to={isRegistration ? '/login' : '/register'}>{isRegistration ? 'Sign in' : 'Create an account'}</Link>
          </p>
        </div>
      </section>
    </main>
  )
}
