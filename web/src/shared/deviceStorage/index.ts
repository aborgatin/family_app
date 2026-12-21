/**
 * A value kept in `localStorage` on this device (a choice, a flag), which survives restarts. When
 * storage is blocked (private mode, a policy), `read` gives `null` and `write` does nothing: every
 * caller then falls back to its default.
 */
export interface DeviceValue {
  read(): string | null;
  /** Stores `value`; `null` removes it. */
  write(value: string | null): void;
}

/** The value under `key` in this device's `localStorage`. */
export function deviceValue(key: string): DeviceValue {
  return {
    read() {
      try {
        return localStorage.getItem(key);
      } catch {
        return null;
      }
    },
    write(value) {
      try {
        if (value === null) localStorage.removeItem(key);
        else localStorage.setItem(key, value);
      } catch {
        // Storage blocked: the caller's default stands next time.
      }
    },
  };
}
