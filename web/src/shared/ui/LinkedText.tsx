import type { MouseEvent } from 'react';
import { linkParts } from '@/shared/links';

interface LinkedTextProps {
  /** Plain text; its http(s) addresses become links. */
  text: string;
}

/**
 * Plain text whose http(s) addresses are links in `accent` that open in a new tab (an Item's
 * Description). A click on a link doesn't reach what is around it, so text that starts editing
 * when tapped still lets its links be followed.
 */
export function LinkedText({ text }: LinkedTextProps) {
  return linkParts(text).map((part, n) =>
    part.link ? (
      <a
        key={n}
        href={part.text}
        target="_blank"
        rel="noopener noreferrer"
        onClick={(event: MouseEvent) => {
          event.stopPropagation();
        }}
        className="text-accent underline"
      >
        {part.text}
      </a>
    ) : (
      part.text
    ),
  );
}
