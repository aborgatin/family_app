/**
 * `value` as one of `codes`, `undefined` for none or one this build doesn't know: a stored or
 * synced string narrowed to a known code (a List icon, a kind kept on the device, the theme).
 */
export function knownCode<T extends string>(
  codes: readonly T[],
  value: string | null | undefined,
): T | undefined {
  return codes.find((code) => code === value);
}
