import Feedback from './Feedback.jsx'

export default function SkippedRecordsNotice({ count }) {
  if (!count) return null
  return (
    <Feedback tone="warning">
      {count === 1 ? 'One record could not be displayed.' : `${count} records could not be displayed.`}
    </Feedback>
  )
}
