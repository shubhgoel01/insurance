const inr = new Intl.NumberFormat('en-IN', { style: 'currency', currency: 'INR' })
const calendar = new Intl.DateTimeFormat('en-IN', { dateStyle: 'medium', timeZone: 'UTC' })

export function formatDate(value) {
  return calendar.format(new Date(`${value}T00:00:00Z`))
}

export function formatLabel(value) {
  return value.toLowerCase().split('_').map(word => word.charAt(0).toUpperCase() + word.slice(1)).join(' ')
}

export function formatMoney(value) {
  return inr.format(value)
}

export function formatTerm(months) {
  return `${months} ${months === 1 ? 'month' : 'months'}`
}
