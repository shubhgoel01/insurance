import { useRef, useState } from 'react'
import { Link } from 'react-router'
import FormField from '../components/FormField.jsx'
import Icon from '../components/Icon.jsx'
import PageHeader from '../components/PageHeader.jsx'
import { helpTopics, searchFaqs } from './helpFaqs.js'
import './HelpPage.css'

const quickLinks = [
  { title: 'Explore Available Products', to: '/products', icon: 'products' },
  { title: 'Get Recommendations', to: '/recommendations', icon: 'recommendations' },
  { title: 'Register a Policy', to: '/policies/register', icon: 'check-circle' },
  { title: 'Make Premium Payments', to: '/payments', icon: 'payments' },
  { title: 'View Payment History', to: '/payment-history', icon: 'history' },
  { title: 'View Profile', to: '/profile', icon: 'user' },
]

function FaqSection() {
  const [query, setQuery] = useState('')
  const [topic, setTopic] = useState('')
  const searchField = useRef(null)
  const results = searchFaqs(query, topic)

  function clear() {
    setQuery('')
    setTopic('')
    searchField.current?.focus()
  }

  return (
    <section className="help-card help-faq" aria-labelledby="help-faq-title">
      <header className="help-faq-header">
        <h2 id="help-faq-title">Frequently asked questions</h2>
        <div className="help-search" role="search" aria-label="Search frequently asked questions">
          <FormField id="help-search" ref={searchField} type="search" label="Search questions"
            placeholder="Try “start date” or “late payment”"
            value={query} onChange={event => setQuery(event.target.value)} />
          <button className="secondary-button" type="button" disabled={!query.trim() && !topic}
            onClick={clear}>Clear filters</button>
        </div>
        <div className="help-topics" role="group" aria-label="Filter questions by topic">
          {[{ id: '', label: 'All topics' }, ...helpTopics].map(({ id, label }) => (
            <button key={id} type="button" className="help-topic"
              aria-pressed={topic === id} aria-controls="help-faq-list" onClick={() => setTopic(id)}>
              {label}
            </button>
          ))}
        </div>
      </header>

      <div id="help-faq-list" className="help-faq-list">
        <p className={results.length ? 'help-faq-count' : 'notice notice-neutral'} role="status">
          {results.length
            ? `${results.length} ${results.length === 1 ? 'question' : 'questions'}`
            : 'No questions match those filters. Try another search or clear the filters.'}
        </p>
        {results.map(({ id, question, answer }) => (
          <details key={id} className="help-question">
            <summary>
              <span>{question}</span>
              <span className="help-question-chevron"><Icon name="chevron-down" /></span>
            </summary>
            <p>{answer}</p>
          </details>
        ))}
      </div>
    </section>
  )
}

function HelpResources() {
  return (
    <div className="help-resources">
      <nav className="help-card help-quick-links" aria-labelledby="help-quick-links-title">
        <h2 id="help-quick-links-title" tabIndex={-1}>Quick links</h2>
        <ul>
          {quickLinks.map(({ to, title, icon }) => (
            <li key={to}>
              <Link className="help-quick-link" to={to}>
                <span className="help-link-icon"><Icon name={icon} /></span>
                <span>{title}</span>
                <span className="help-link-arrow"><Icon name="chevron-down" /></span>
              </Link>
            </li>
          ))}
        </ul>
      </nav>
      <section className="help-card help-contact" aria-labelledby="help-contact-title">
        <span className="help-link-icon"><Icon name="help" /></span>
        <div>
          <h2 id="help-contact-title">Direct support</h2>
          <p id="help-ticket-status">Facing a problem? Get a response within 24 hours.</p>
          <button className="secondary-button" type="button" aria-describedby="help-ticket-status" disabled>
            Raise a ticket
          </button>
        </div>
      </section>
    </div>
  )
}

export default function HelpPage() {
  return (
    <div className="help-page">
      <div className="help-banner">
        <PageHeader title="Help & Support"
          description="Find answers about your account, insurance policies, and premium payments." />
        <span className="help-banner-icon"><Icon name="help" /></span>
        <a className="help-banner-link" href="#help-quick-links-title">Go to quick links</a>
      </div>
      <div className="help-layout">
        <FaqSection />
        <HelpResources />
      </div>
    </div>
  )
}
