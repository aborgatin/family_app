/** The small grey heading above a section of a screen; `id` names the section by it. */
export function SectionHeading({ id, children }: { id: string; children: string }) {
  return (
    <h2 id={id} className="text-footnote text-secondary-label uppercase">
      {children}
    </h2>
  );
}
