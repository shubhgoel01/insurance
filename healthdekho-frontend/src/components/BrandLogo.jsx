export default function BrandLogo({ onDark = false }) {
  return (
    <svg
      className={onDark ? 'brand-logo brand-logo--dark' : 'brand-logo'}
      viewBox="0 0 194 40"
      role="img"
      aria-label="HealthDekho"
    >
      <path
        d="M20 2.5c4.8 3.4 10 4.9 16 5.7v10.5c0 9.2-6 15.4-16 19.1-10-3.7-16-9.9-16-19.1V8.2c6-.8 11.2-2.3 16-5.7Z"
        fill="var(--brand-accent)"
      />
      <path d="m12.7 20 4.7 4.7 9.7-9.8" fill="none" stroke="var(--brand-check)"
        strokeWidth="2.8" strokeLinecap="round" strokeLinejoin="round" />
      <g transform="translate(46 0)" fill="none" stroke="currentColor" strokeWidth="2.65"
        strokeLinecap="round" strokeLinejoin="round">
        <path d="M1.5 11.5v17m11-17v17m-11-8.5h11m6 3.2H28c0-3.6-1.9-5.5-4.6-5.5-3 0-5.1 2.2-5.1 5.6 0 3.3 2.2 5.4 5.3 5.4 1.7 0 3-.5 4-1.4m14.2-9.4v10.6m0-8.9c-.9-1.2-2.2-1.9-4-1.9-2.9 0-5 2.3-5 5.5s2.1 5.5 5 5.5c1.8 0 3.1-.7 4-1.9m6-16.2v17.9m6.2-14.1v10.3c0 2.8 1.5 4.2 4.3 3.7m-6-10.4h6m5-7.4v17.9m0-6c0-2.8 1.8-4.8 4.3-4.8 2.4 0 3.7 1.6 3.7 4.1v6.7" />
        <path stroke="var(--brand-accent)" d="M78 11.5h4.1c5.3 0 8.5 3.5 8.5 8.5s-3.2 8.5-8.5 8.5H78v-17Zm17 11.7h9.5c0-3.6-1.9-5.5-4.6-5.5-3 0-5.1 2.2-5.1 5.6 0 3.3 2.2 5.4 5.3 5.4 1.7 0 3-.5 4-1.4m5.4-16.7v17.9m7.8-10.6-7.8 7.3m3-2.7 5.3 6m4.7-17.9v17.9m0-6c0-2.8 1.8-4.8 4.3-4.8 2.4 0 3.7 1.6 3.7 4.1v6.7m10.2.2c-3.2 0-5.5-2.3-5.5-5.5s2.3-5.5 5.5-5.5 5.5 2.3 5.5 5.5-2.3 5.5-5.5 5.5Z" />
      </g>
    </svg>
  )
}
