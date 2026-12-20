interface BadgeProps {
  /** Already translated, a word or two («Обсуждаем»). */
  children: string;
  /** `neutral` (default) for a fact about the thing, `attention` (orange) for what waits on the Member. */
  tone?: 'neutral' | 'attention';
}

const TONES = {
  neutral: 'bg-fill text-label',
  attention: 'bg-attention-fill text-on-attention',
};

/**
 * A small rounded label in `caption` next to or under a row's text: neutral («Обсуждаем», «Не
 * будем») or orange («Ждёт ответа»). Text, read as part of the row; it never takes input.
 */
export function Badge({ children, tone = 'neutral' }: BadgeProps) {
  return (
    <span
      className={`inline-flex items-center rounded-md px-1.5 py-px text-caption font-semibold whitespace-nowrap ${TONES[tone]}`}
    >
      {children}
    </span>
  );
}
