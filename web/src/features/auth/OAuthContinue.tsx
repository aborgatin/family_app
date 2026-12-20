import { useEffect, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Navigate } from 'react-router';
import { leavePage } from '@/shared/browser';
import { StatusScreen } from '@/shared/ui';
import { fetchSavedAuthorization } from './authApi';

/** `?continue=oauth` on `/login`: the server sent an Assistant's authorization here (spec #167). */
export function continuesToAuthorization(search: string): boolean {
  return new URLSearchParams(search).get('continue') === 'oauth';
}

/** The saved URL as an absolute one, if it is on this app's origin; anything else is refused. */
function sameOrigin(url: string | undefined): string | undefined {
  if (url === undefined) return undefined;
  try {
    const resolved = new URL(url, window.location.origin);
    return resolved.origin === window.location.origin ? resolved.href : undefined;
  } catch {
    return undefined;
  }
}

/**
 * After logging in from `/login?continue=oauth`: asks the server for the authorization request it
 * saved before sending the browser to login, and loads it as a whole page, only on this origin.
 * With nothing saved, a target elsewhere or a failure, Home opens instead.
 */
export function OAuthContinue() {
  const { t } = useTranslation();
  const [refused, setRefused] = useState(false);

  useEffect(() => {
    let active = true;
    fetchSavedAuthorization().then(
      (saved) => {
        const target = sameOrigin(saved?.url);
        if (!active) return;
        if (target === undefined) setRefused(true);
        else leavePage(target);
      },
      () => {
        if (active) setRefused(true);
      },
    );
    return () => {
      active = false;
    };
  }, []);

  if (refused) return <Navigate to="/" replace />;
  return <StatusScreen role="status">{t('common.loading')}</StatusScreen>;
}
