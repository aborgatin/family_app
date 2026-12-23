import { useCallback, useEffect, useRef, useState } from 'react';
import { uploadFailureMessages, type ErrorMessage, type UploadOptions } from '@/shared/api';

/**
 * One upload at a time of a screen or sheet: `part` of it has gone out (0 to 1), `undefined` while
 * none runs; `failure` is why the last one failed. `run` resolves with whether it succeeded;
 * `cancel` stops it, as leaving the screen does.
 */
export function useVideoUpload() {
  const [part, setPart] = useState<number>();
  const [failure, setFailure] = useState<ErrorMessage>();
  const running = useRef<AbortController>(undefined);

  useEffect(
    () => () => {
      running.current?.abort();
    },
    [],
  );

  const run = useCallback(
    async (upload: (options: UploadOptions) => Promise<void>): Promise<boolean> => {
      const controller = new AbortController();
      const { signal } = controller;
      running.current = controller;
      setFailure(undefined);
      setPart(0);
      try {
        await upload({ onProgress: setPart, signal });
        return !signal.aborted;
      } catch (error: unknown) {
        if (!signal.aborted) {
          setFailure(uploadFailureMessages(error, [], 'links.video.needsInternet').formMessage);
        }
        return false;
      } finally {
        if (running.current === controller) {
          running.current = undefined;
          setPart(undefined);
        }
      }
    },
    [],
  );

  const cancel = useCallback(() => {
    running.current?.abort();
    running.current = undefined;
    setPart(undefined);
  }, []);

  return { part, failure, run, cancel };
}
