import { useLayoutEffect, useRef, useState } from 'react';
import { ROW_FRAME } from './GroupedSection';
import { LinkedText } from './LinkedText';
import { ListRow } from './ListRow';

interface CutTextProps {
  /** Shown with its line breaks; its http(s) addresses are links. */
  text: string;
  /** Already translated: a line in `secondary-label` over the text (who wrote it). */
  heading?: string;
  /** How many lines show; a longer text is cut after them with «…». */
  lines: number;
  /**
   * The screen with the whole of it, a row under the text: only while the text is cut, or `always`,
   * when there is more than this text (a thread's other posts).
   */
  more: { label: string; to: string; state?: unknown; always?: boolean };
}

/**
 * The start of a text to read on another screen, as rows of a `GroupedSection`: up to `lines` lines
 * of it, and the way to the whole of a longer one. Whether it is longer is measured, again when the
 * width or the size of the text changes.
 */
export function CutText({ text, heading, lines, more }: CutTextProps) {
  const shown = useRef<HTMLParagraphElement>(null);
  const [cut, setCut] = useState(false);

  useLayoutEffect(() => {
    const element = shown.current;
    if (element === null) return;
    const measure = () => {
      // A pixel more is rounding: a line is some twenty.
      setCut(element.scrollHeight > element.clientHeight + 1);
    };
    measure();
    const watch = new ResizeObserver(measure);
    watch.observe(element);
    return () => {
      watch.disconnect();
    };
  }, [text, lines]);

  return (
    <>
      <div className={`${ROW_FRAME} py-2.5 text-body`}>
        {heading !== undefined && (
          <p className="pb-1 text-subhead wrap-anywhere text-secondary-label">{heading}</p>
        )}
        {text !== '' && (
          <p
            ref={shown}
            data-lines={lines}
            style={{ WebkitLineClamp: lines }}
            className="[display:-webkit-box] overflow-hidden wrap-anywhere whitespace-pre-wrap select-text [-webkit-box-orient:vertical]"
          >
            <LinkedText text={text} />
          </p>
        )}
      </div>
      {(cut || more.always === true) && (
        <ListRow title={more.label} to={more.to} state={more.state} />
      )}
    </>
  );
}
