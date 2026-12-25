import { BACK_LINK_MARK, Link } from './Link';
import type { PageBack } from './Page';

/**
 * The back button of a nav bar (`Page`, `FileViewer`): a chevron and the previous screen's title.
 * A screen that shows it can be swiped back too, with no code of its own (`SwipeBack`).
 */
export function BackLink({ back }: { back: PageBack }) {
  return (
    <Link to={back.to} icon="back" isBack>
      {back.title}
    </Link>
  );
}

/** The back button of the screen on show, if it has one: pressing it goes back. */
export function shownBackLink(): HTMLElement | null {
  return document.querySelector<HTMLElement>(`[${BACK_LINK_MARK}]`);
}
