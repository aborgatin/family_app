import type { ReactNode } from 'react';
import { SECTIONS_COLUMN } from './Sections';
import { TAB_CONTENT } from './tabSlide';

/**
 * What the chosen tab of a screen holds, under its `SegmentedControl` with `tabs`, inside the
 * screen's `Sections`: on touch it follows a finger that swipes between the tabs (`SwipeBack`).
 */
export function TabContent({ children }: { children: ReactNode }) {
  return (
    <div className="relative">
      <div {...TAB_CONTENT} className={SECTIONS_COLUMN}>
        {children}
      </div>
    </div>
  );
}
