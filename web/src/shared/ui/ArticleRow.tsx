import { Fragment, type ReactNode } from 'react';
import { ROW_FRAME } from './GroupedSection';
import { LinkedText } from './LinkedText';

/** A part of an article: a heading, a paragraph, or a picture, whose `text` is then its caption. */
export interface ArticleRowPart {
  text: string;
  heading?: boolean;
  /** A `PictureStrip` of one. */
  picture?: ReactNode;
}

/**
 * An article to read, whole in one row of a `GroupedSection`, so without lines between its parts:
 * headings under the screen's title, paragraphs with their line breaks and pictures with their
 * captions, in order. The http(s) addresses in the text are links.
 */
export function ArticleRow({ parts }: { parts: readonly ArticleRowPart[] }) {
  return (
    <div className={`${ROW_FRAME} flex flex-col gap-3 py-3 text-body wrap-anywhere select-text`}>
      {/* The parts have no ids, and none moves while the article is open. */}
      {parts.map(({ text, heading = false, picture }, place) => (
        <Fragment key={place}>
          {picture}
          {text !== '' &&
            (heading ? (
              <h2 className="font-semibold not-first:pt-2">{text}</h2>
            ) : (
              <p
                className={
                  picture === undefined
                    ? 'whitespace-pre-wrap'
                    : '-mt-1.5 text-footnote text-secondary-label'
                }
              >
                <LinkedText text={text} />
              </p>
            ))}
        </Fragment>
      ))}
    </div>
  );
}
