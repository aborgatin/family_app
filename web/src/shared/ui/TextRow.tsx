import type { ReactNode } from 'react';
import { ROW_FRAME } from './GroupedSection';
import { LinkedText } from './LinkedText';

interface TextRowProps {
  /** Shown whole, with its line breaks; its http(s) addresses are links. */
  text: string;
  /** Its place in a list of them (a Recipe's steps), a grey number at the left. */
  number?: number;
  /** What belongs to the text, under it in the same row (a post's `PictureStrip`). */
  below?: ReactNode;
}

/**
 * A text to read as a row of a `GroupedSection`: a Recipe's note, or a numbered step of it. An empty
 * one takes no room over what is `below`.
 */
export function TextRow({ text, number, below }: TextRowProps) {
  return (
    <div className={`${ROW_FRAME} flex gap-3 py-2.5 text-body`}>
      {number !== undefined && (
        <span className="min-w-5 shrink-0 font-semibold text-secondary-label tabular-nums">
          {number}
        </span>
      )}
      <div className="flex min-w-0 flex-1 flex-col gap-2.5">
        {text !== '' && (
          <p className="wrap-anywhere whitespace-pre-wrap select-text">
            <LinkedText text={text} />
          </p>
        )}
        {below}
      </div>
    </div>
  );
}
