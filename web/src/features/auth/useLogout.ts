import { useState } from 'react';
import { asApiError, errorMessage, type ErrorMessage, NETWORK_UNAVAILABLE } from '@/shared/api';
import { clearKeptFiles } from '@/shared/files';
import { forgetSubscription } from '@/shared/push';
import { dropDeferredDelete, flushOutbox, stopSyncAndWipe } from '@/shared/sync';
import { logout, markLogoutPending } from './logoutApi';
import { useSession } from './session';

/**
 * Logging this device out (spec #3 "Logout"): the only data access of `LogoutSection`.
 *
 * `logOut()` drops a delete that can still be undone (the row stays, also when the logout is then
 * cancelled or fails) and sends unsent changes first. When they can't be sent (the server can't be reached, or
 * the session has already ended) it sets `unsentWarning` instead: the Member confirms with
 * `logOut({discardUnsent: true})` or cancels with `dismissWarning()`. Then the server's logout,
 * and every table of the local store is wiped (rows, Outbox, the owner and its copy), and the files
 * kept here (opened Documents, covers) are deleted, so nothing of the Member's data stays on the device and
 * an offline start can't open as them. When the server can't be reached the device logs out at
 * once, and the server is told when it can be (a pending logout, `logoutApi.ts`); a session that
 * has already ended counts as logged out.
 */
export function useLogout() {
  const { loggedOut } = useSession();
  const [error, setError] = useState<ErrorMessage>();
  const [pending, setPending] = useState(false);
  const [unsentWarning, setUnsentWarning] = useState(false);

  async function logOut({ discardUnsent = false }: { discardUnsent?: boolean } = {}) {
    setError(undefined);
    setPending(true);
    // First, so its time can't be up while the server answers.
    dropDeferredDelete();
    if (!discardUnsent) {
      try {
        await flushOutbox();
      } catch {
        setPending(false);
        setUnsentWarning(true);
        return;
      }
    }
    // While the session lasts: the server forgets this device's push subscription.
    await forgetSubscription();
    try {
      await logout();
    } catch (failure: unknown) {
      const apiError = asApiError(failure);
      if (apiError.code === NETWORK_UNAVAILABLE) {
        // Logged out on this device now; the server is told once it can be reached.
        markLogoutPending();
      } else if (apiError.code !== 'auth.required') {
        // `auth.required`: the session had already ended (e.g. expired): logged out either way.
        setPending(false);
        setError(errorMessage(apiError));
        return;
      }
    }
    await stopSyncAndWipe();
    // The files kept here (opened Documents, covers) go too.
    await clearKeptFiles();
    loggedOut();
  }

  return {
    logOut,
    pending,
    error,
    unsentWarning,
    /** Hides the warning: the Member cancelled and keeps everything. */
    dismissWarning: () => {
      setUnsentWarning(false);
    },
  };
}
