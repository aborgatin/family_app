/**
 * A value kept in the browser's storage on this device (a choice, a flag). When storage is blocked (private mode, a policy), `read` gives `null` and `write` does nothing: every
 * caller then falls back to its default.
 */
export interface DeviceValue {
  read(): string | null;
  /** Stores `value`; `null` removes it. */
  write(value: string | null): void;
}

/** The value under `key` in this device's `localStorage`, which survives restarts. */
export function deviceValue(key: string): DeviceValue {
  return storedValue(() => localStorage, key);
}

/** The value under `key` in this window's `sessionStorage`, which survives a reload only. */
export function windowValue(key: string): DeviceValue {
  return storedValue(() => sessionStorage, key);
}

/** `storage` is a function: with storage blocked, even naming it throws. */
function storedValue(storage: () => Storage, key: string): DeviceValue {
  return {
    read() {
      try {
        return storage().getItem(key);
      } catch {
        return null;
      }
    },
    write(value) {
      try {
        if (value === null) storage().removeItem(key);
        else storage().setItem(key, value);
      } catch {
        // Storage blocked: the caller's default stands next time.
      }
    },
  };
}
