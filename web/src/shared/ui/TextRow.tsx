import { ROW_FRAME } from './GroupedSection';
import { LinkedText } from './LinkedText';

interface TextRowProps {
  /** Shown whole, with its line breaks; its http(s) addresses are links. */
  text: string;
  /** Its place in a list of them (a Recipe's steps), a grey number at the left. */
  number?: number;
}

/** A text to read as a row of a `GroupedSection`: a Recipe's note, or a numbered step of it. */
export function TextRow({ text, number }: TextRowProps) {
  return (
    <div className={`${ROW_FRAME} flex gap-3 py-2.5 text-body`}>
      {number !== undefined && (
        <span className="min-w-5 shrink-0 font-semibold text-secondary-label tabular-nums">
          {number}
        </span>
      )}
      <p className="min-w-0 flex-1 wrap-anywhere whitespace-pre-wrap select-text">
        <LinkedText text={text} />
      </p>
    </div>
  );
}
