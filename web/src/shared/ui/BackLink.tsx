import { ControlInside } from './Button';
import { controlClasses } from './controlStyles';
import { RouterLink } from './linkState';
import type { PageBack } from './Page';

const MARK = 'data-back-link';

/**
 * The back button of a nav bar (`Page`, `FileViewer`): a chevron and the previous screen's title.
 * A screen that shows it can be swiped back too, with no code of its own (`SwipeBack`).
 */
export function BackLink({ back }: { back: PageBack }) {
  return (
    <RouterLink to={back.to} className={controlClasses('plain', 'regular')} {...{ [MARK]: '' }}>
      <ControlInside icon="back">{back.title}</ControlInside>
    </RouterLink>
  );
}

/** The back button of the screen on show, if it has one: pressing it goes back. */
export function shownBackLink(): HTMLElement | null {
  return document.querySelector<HTMLElement>(`[${MARK}]`);
}
