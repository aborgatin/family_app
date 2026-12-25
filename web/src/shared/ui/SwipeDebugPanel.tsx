import { useTranslation } from 'react-i18next';
import { useSwipeDebug, useSwipeReport } from './swipeDebug';

/**
 * While «Отладка свайпов» is on: the last touch in numbers, and what came of it, over the bottom of
 * the screen. It stays after the finger is lifted, and takes no touches.
 */
export function SwipeDebugPanel() {
  const { t } = useTranslation();
  const { on } = useSwipeDebug();
  const report = useSwipeReport();
  if (!on) return null;
  return (
    <div
      aria-hidden="true"
      data-swipe-debug=""
      className={
        'pointer-events-none fixed inset-x-4 bottom-[max(1rem,env(safe-area-inset-bottom))] z-30 ' +
        'mx-auto max-w-sm rounded-xl bg-cell p-3 text-footnote tabular-nums shadow-lg'
      }
    >
      {report === undefined ? (
        t('swipeDebug.waiting')
      ) : (
        <>
          <p className="font-semibold">
            {t(`swipeDebug.verdict.${report.verdict}`, { px: Math.ceil(report.left ?? 0) })}
          </p>
          <p>
            {t('swipeDebug.sideways', {
              now: Math.round(report.dx),
              right: Math.round(report.furthestRight),
              left: Math.round(report.furthestLeft),
            })}
          </p>
          <p>
            {t('swipeDebug.returned', {
              px: Math.round(
                report.furthestRight >= report.furthestLeft
                  ? report.furthestRight - report.dx
                  : report.furthestLeft + report.dx,
              ),
              vertical: Math.round(Math.abs(report.dy)),
            })}
          </p>
          <p>
            {t('swipeDebug.start', { x: Math.round(report.startX), ms: Math.round(report.ms) })}
          </p>
        </>
      )}
    </div>
  );
}
