const registrationEmail = /^(?=.{1,64}@)(?=.{1,254}$)[A-Za-z0-9!#$%&'*+/=?^_\x60{|}~-]+(?:\.[A-Za-z0-9!#$%&'*+/=?^_\x60{|}~-]+)*@(?:[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?\.)+(?:[A-Za-z]{2,63}|[Xx][Nn]--[A-Za-z0-9](?:[A-Za-z0-9-]{0,57}[A-Za-z0-9])?)(?![\s\S])/
const indianMobile = /^(?:\+91)?[6-9][0-9]{9}(?![\s\S])/

export function registrationEmailError(email) {
  if (!email) return 'Email is required.'
  return registrationEmail.test(email) ? '' : 'Enter a valid email address with a domain suffix such as .com or .in.'
}

export function registrationPhoneError(phone) {
  if (!phone) return 'Phone number is required.'
  return indianMobile.test(phone) ? '' : 'Enter a 10-digit Indian mobile number starting with 6, 7, 8 or 9, with an optional +91 prefix.'
}
