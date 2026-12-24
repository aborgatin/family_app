import type { ParseKeys } from 'i18next';
import { useCallback, useState } from 'react';
import { uploadFailureMessages, type ErrorMessage } from '@/shared/api';

/**
 * Asks the server to get something from a Link's source. `ask` answers whether it took it; `failure`
 * is why it didn't: `offline` without a connection.
 */
export function useAsking(send: () => Promise<void>, offline: ParseKeys) {
  const [failure, setFailure] = useState<ErrorMessage>();
  const ask = useCallback(async () => {
    setFailure(undefined);
    try {
      await send();
      return true;
    } catch (error: unknown) {
      setFailure(uploadFailureMessages(error, [], offline).formMessage);
      return false;
    }
  }, [send, offline]);
  return { failure, ask };
}
