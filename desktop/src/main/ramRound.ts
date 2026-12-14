/**
 * El sistema informa un poco menos que la RAM instalada (reserva una parte): 16 GB se ven como 15,5. Se redondea
 * hacia arriba al GB; si no, un juego que pide 16 GB daría "puede andar justo" en una PC con 16 GB.
 */
export function installedRamMb(bytes: number): number | null {
  if (!bytes) return null
  return Math.ceil(bytes / 1024 ** 3) * 1024
}
