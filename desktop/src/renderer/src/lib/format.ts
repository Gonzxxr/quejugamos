const ars = new Intl.NumberFormat('es-AR', { maximumFractionDigits: 0 })
const usd = new Intl.NumberFormat('es-AR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
const int = new Intl.NumberFormat('es-AR')

/** 11395 → "$ 11.395" */
export function formatArs(pesos: number): string {
  return `$ ${ars.format(pesos)}`
}

/** 569 → "US$ 5,69" */
export function formatUsd(cents: number): string {
  return `US$ ${usd.format(cents / 100)}`
}

/** Minutos jugados: 39300 → "655 h", 90 → "1,5 h", 45 → "45 min", 0 → "Sin jugar" */
export function formatPlaytime(minutes: number): string {
  if (minutes <= 0) return 'Sin jugar'
  if (minutes < 60) return `${minutes} min`
  const hours = minutes / 60
  return hours < 10 ? `${int.format(Math.round(hours * 10) / 10)} h` : `${int.format(Math.round(hours))} h`
}

/** Segundos hasta poder volver a hacer algo: 14400 → "4 h", 600 → "10 min" */
export function formatWait(seconds: number): string {
  if (seconds < 60) return 'menos de un minuto'
  const minutes = Math.ceil(seconds / 60)
  if (minutes < 60) return `${minutes} min`
  const hours = Math.ceil(minutes / 60)
  return `${hours} h`
}

export function formatCount(n: number): string {
  return int.format(n)
}
