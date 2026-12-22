import { useEffect, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { createPath, useLocation } from 'react-router';
import { HOME_PATH } from '@/features/home';
import { takeUpdate, type NoUpdate } from '@/shared/pwa';
import { Button, Link, StatusScreen } from '@/shared/ui';

/**
 * An address this version of the app doesn't have (#232). It may be a screen of a newer version (a
 * push opens it, and the phone still runs the old one), so the app updates itself first and
 * reloads here; with no newer version, «Такой страницы нет».
 */
export function UnknownAddressPage() {
  const address = createPath(useLocation());
  return <UpdateAt key={address} address={address} />;
}

function UpdateAt({ address }: { address: string }) {
  const { t } = useTranslation();
  const [outcome, setOutcome] = useState<NoUpdate>();
  const [attempt, setAttempt] = useState(1);
  useEffect(() => takeUpdate(address, setOutcome), [address, attempt]);

  const tryAgain = () => {
    setOutcome(undefined);
    setAttempt(attempt + 1);
  };

  if (outcome === undefined) {
    return <StatusScreen role="status">{t('unknownAddress.updating')}</StatusScreen>;
  }
  if (outcome === 'late') {
    return (
      <StatusScreen
        role="alert"
        action={<Button onClick={tryAgain}>{t('unknownAddress.tryAgain')}</Button>}
      >
        {t('unknownAddress.late')}
      </StatusScreen>
    );
  }
  return (
    <StatusScreen role="alert" action={<Link to={HOME_PATH}>{t('common.toHome')}</Link>}>
      {t('unknownAddress.notFound')}
    </StatusScreen>
  );
}
