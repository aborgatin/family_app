import { useId, type ReactNode } from 'react';

interface TitledSectionsProps {
  /** Already translated; shown above the groups in a larger bold type, and names them (a region). */
  title: string;
  /** The `GroupedSection`s under the title. */
  children: ReactNode;
}

/**
 * Several `GroupedSection`s under one title, as part of a `Sections` page: the hub's «Цели 2026»
 * over its Life area groups. Spaced like `Sections`.
 */
export function TitledSections({ title, children }: TitledSectionsProps) {
  const id = useId();
  return (
    <section aria-labelledby={id} className="flex flex-col gap-3">
      <h2 id={id} className="px-4 text-title3 font-semibold text-label">
        {title}
      </h2>
      <div className="flex flex-col gap-8 pointer-fine:gap-6">{children}</div>
    </section>
  );
}
