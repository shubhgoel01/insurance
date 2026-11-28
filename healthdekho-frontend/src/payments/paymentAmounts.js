export { moneyResponseConfig as paymentResponseConfig } from '../api/moneyResponse.js'

export const paymentMethods = {
  UPI: 'UPI',
  DEBIT_CARD: 'Debit Card',
  CREDIT_CARD: 'Credit Card',
  NET_BANKING: 'Net Banking',
}

export function toPaise(value) {
  const decimal = String(value).trim()
  if (!/^(?:\d+(?:\.\d{0,2})?|\.\d{1,2})$/.test(decimal)) return null

  const [whole, fraction = ''] = decimal.split('.')
  return BigInt(whole || '0') * 100n + BigInt(fraction.padEnd(2, '0'))
}

export function fromPaise(paise) {
  return `${paise / 100n}.${String(paise % 100n).padStart(2, '0')}`
}

export function paymentBody(installmentNumbers, paise, paymentMethod) {
  // The amount stays a JSON number, with digits derived exclusively from integer paise.
  return `{"installmentNumbers":${JSON.stringify(installmentNumbers)},"amount":${fromPaise(paise)},"paymentMethod":${JSON.stringify(paymentMethod)}}`
}
