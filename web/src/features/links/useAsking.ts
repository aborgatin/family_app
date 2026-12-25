import type { ParseKeys, TFunction } from 'i18next';
import { useCallback, useState } from 'react';
import { uploadFailureMessages, type ErrorMessage } from '@/shared/api';

/**
 * Asks the server to get something from a Link's source. `ask` answers whether it took it; `failure`
 * is why it didn't: `offline` without a connection. `forget` takes the failure back.
 */
export function useAsking(send: () => Promise<void>, offline: ParseKeys) {
  const [failure, setFailure] = useState<ErrorMessage>();
  const forget = useCallback(() => {
    setFailure(undefined);
  }, []);
  const ask = useCallback(async () => {
    forget();
    try {
      await send();
      return true;
    } catch (error: unknown) {
      setFailure(uploadFailureMessages(error, [], offline).formMessage);
      return false;
    }
  }, [send, offline, forget]);
  return { failure, ask, forget };
}

/** Why asking didn't work, as a `GroupedSection`'s message; `false` when nothing failed. */
export function failureMessage(failure: ErrorMessage | undefined, t: TFunction) {
  return failure !== undefined && { text: t(failure.key, failure.values), tone: 'error' as const };
}
