import { Badge } from './Badge';
import { ROW_FRAME } from './GroupedSection';
import { Initials } from './Initials';
import { LinkedText } from './LinkedText';

interface CommentRowProps {
  /** The writer's name, for their initial; none while the writer isn't known on this device. */
  name?: string;
  /** Already translated: «Анна · сегодня 10:12». */
  meta: string;
  /** Already translated: an orange `Badge` after the meta line («Ждёт ответа»). */
  badge?: string;
  /** As written, its line breaks kept and its http(s) addresses links. */
  text: string;
  /** Tinted orange: something waiting on someone (a question awaiting an answer). */
  tinted?: boolean;
}

/**
 * One comment as a row of a `GroupedSection` (an Idea's Discussion, #192): the writer's initial,
 * a meta line in `subhead` (name, time, an optional `Badge`) and the text under it. An `article`,
 * its text read in order.
 */
export function CommentRow({ name, meta, badge, text, tinted = false }: CommentRowProps) {
  return (
    <article
      className={`${ROW_FRAME} flex gap-3 py-2.5 [--separator-inset:3.75rem] ${tinted ? 'bg-attention-tint' : ''}`}
    >
      <span className="w-8 shrink-0 pt-0.5 pointer-fine:w-7">
        {name !== undefined && <Initials name={name} />}
      </span>
      <div className="min-w-0 flex-1">
        <p className="flex flex-wrap items-center gap-x-2 text-subhead text-secondary-label">
          <span>{meta}</span>
          {badge !== undefined && <Badge tone="attention">{badge}</Badge>}
        </p>
        <p className="text-body break-words whitespace-pre-wrap text-label">
          <LinkedText text={text} />
        </p>
      </div>
    </article>
  );
}
