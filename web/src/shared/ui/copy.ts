import { useEffect, useState } from 'react';
import type { SectionMessage } from './GroupedSection';

/** How long the footer says the copy worked. */
export const COPIED_MS = 3000;

type Copy = 'idle' | 'copied' | 'failed';

/** Already translated: «Адрес скопирован», and «Не удалось скопировать адрес» in red. */
interface CopyMessages {
  copied: string;
  failed: string;
}

/**
 * A «Скопировать»: `copy(text)` writes `text` to the clipboard (`navigator.clipboard.writeText`),
 * and `message` is the footer line (`GroupedSection` `messages`) saying how it went: `copied`
 * (`announce`) for 3 s, or `failed` in red until the next copy; `undefined` otherwise.
 */
export function useCopy(messages: CopyMessages) {
  const [state, setState] = useState<Copy>('idle');
  useEffect(() => {
    if (state !== 'copied') return;
    const timer = setTimeout(() => {
      setState('idle');
    }, COPIED_MS);
    return () => {
      clearTimeout(timer);
    };
  }, [state]);

  async function copy(text: string) {
    setState('idle');
    try {
      await navigator.clipboard.writeText(text);
      setState('copied');
    } catch {
      setState('failed');
    }
  }

  const message: SectionMessage | undefined =
    state === 'copied'
      ? { text: messages.copied, announce: true }
      : state === 'failed'
        ? { text: messages.failed, tone: 'error' }
        : undefined;
  return { copy, message };
}
