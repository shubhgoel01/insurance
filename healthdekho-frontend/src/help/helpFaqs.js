export const helpTopics = [
  { id: 'account', label: 'Account' },
  { id: 'products', label: 'Products & eligibility' },
  { id: 'registration', label: 'Registration' },
  { id: 'payments', label: 'Payments' },
  { id: 'recommendations', label: 'Recommendations' },
]

const questions = [
  {
    id: 'sign-in',
    topic: 'account',
    keywords: 'login log in account access',
    question: 'How do I sign in to HealthDekho?',
    answer: 'Use the email address and password you registered with. If your session expires, sign in again. You can create an account from the sign-in page if you are new to HealthDekho.',
  },
  {
    id: 'password',
    topic: 'account',
    keywords: 'forgot password recovery',
    question: 'Can I reset my password in HealthDekho?',
    answer: 'Password reset is unavailable in the current app. If sign-in fails, check that you are using the email address and password you registered with.',
  },
  {
    id: 'profile',
    topic: 'account',
    keywords: 'DOB contact information',
    question: 'Where can I see my profile information?',
    answer: 'Open Profile to see your full name, date of birth, email address, and phone number if one is on file. Profile information is read-only.',
  },
  {
    id: 'find-products',
    topic: 'products',
    question: 'How do I find available insurance products?',
    answer: 'Open Available Products to see active plans you have yet to register. Search by policy name or product code, or filter by policy type and premium frequency.',
  },
  {
    id: 'eligibility',
    topic: 'products',
    question: 'How does HealthDekho check whether I am eligible?',
    answer: 'When you submit a registration, HealthDekho uses your profile date of birth to check your age on the selected start date. Entry-age limits depend on the product. Check the specific policy terms for its requirements.',
  },
  {
    id: 'register',
    topic: 'registration',
    question: 'How do I register a policy?',
    answer: 'Choose Register on an available product in Available Products or Recommendations to open the form with that product selected. You can also open Register a Policy and choose from your available products. Review the start date and premium details, then confirm. A successful registration provides your policy number and installment schedule.',
  },
  {
    id: 'start-date',
    topic: 'registration',
    question: 'Which policy start dates can I choose?',
    answer: 'Choose today or a future date. HealthDekho uses India Standard Time to determine today and checks the date when you confirm registration.',
  },
  {
    id: 'schedule',
    topic: 'payments',
    question: 'How do premium frequency and installment dates work?',
    answer: 'Depending on the product, installments are monthly, quarterly, half-yearly, or yearly. The first installment is due on the policy start date. HealthDekho generates the confirmed schedule after registration. Open Premium Payments to see the due dates for your policy.',
  },
  {
    id: 'penalty',
    topic: 'payments',
    question: 'When does a late-payment penalty apply?',
    answer: 'Each installment has a grace period of one calendar month. An unpaid balance becomes overdue after the grace period ends. The first payment after that date includes a one-time penalty of 10% of the outstanding premium for that installment. Premium Payments shows the applicable penalty and grace-period end date.',
  },
  {
    id: 'payment',
    topic: 'payments',
    question: 'Can I make a full or partial premium payment?',
    answer: 'Select installments in Premium Payments. Selecting a later installment also selects earlier ones with outstanding premium. Pay the displayed total or enter a smaller amount. Any applicable penalty must be covered in full before the payment is applied to that installment’s premium. Payments are simulated.',
  },
  {
    id: 'unconfirmed-payment',
    topic: 'payments',
    question: 'What should I do if a payment can’t be confirmed?',
    answer: 'In Premium Payments, choose Refresh and check payment. Review the refreshed policy transactions before making another payment.',
  },
  {
    id: 'history',
    topic: 'payments',
    question: 'Where can I find my payment history and transaction references?',
    answer: 'Open Payment History to see recorded payments across your policies, including their transaction references. Search by reference or policy number on the current page. A payment receipt lists a separate reference for each installment that received a payment.',
  },
  {
    id: 'ai',
    topic: 'recommendations',
    question: 'How do AI insurance recommendations work?',
    answer: 'Open Recommendations to get suggestions from the available catalog. You can use your age, insurance goals, preferred term, or insurance type to guide the results. Review the reasons and suitability for each suggestion, or open a saved recommendation. Registration is confirmed separately.',
  },
]

export function searchFaqs(query, topic) {
  const words = normalizeSearch(query).split(/\s+/).filter(Boolean)
  return questions.filter(entry => {
    if (topic && entry.topic !== topic) return false
    const topicLabel = helpTopics.find(item => item.id === entry.topic)?.label
    const searchable = normalizeSearch(`${entry.question} ${entry.answer} ${topicLabel} ${entry.keywords ?? ''}`)
    return words.every(word => searchable.includes(word))
  })
}

function normalizeSearch(text) {
  return text.toLowerCase().replace(/[’']/g, '')
}
